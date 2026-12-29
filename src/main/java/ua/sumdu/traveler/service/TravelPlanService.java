package ua.sumdu.traveler.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import ua.sumdu.traveler.api.dto.CreatePlanRequest;
import ua.sumdu.traveler.api.dto.UpdatePlanRequest;
import ua.sumdu.traveler.cache.PlanCache;
import ua.sumdu.traveler.domain.PlanEvent.TravelPlanUpdated;
import ua.sumdu.traveler.domain.TravelPlanAggregate;
import ua.sumdu.traveler.error.NotFoundException;
import ua.sumdu.traveler.eventstore.EventSerializer;
import ua.sumdu.traveler.eventstore.EventStore;
import ua.sumdu.traveler.eventstore.StoredEvent;
import ua.sumdu.traveler.model.PlanEventView;
import ua.sumdu.traveler.model.TravelPlan;
import ua.sumdu.traveler.repository.LocationRepository;
import ua.sumdu.traveler.repository.PhotoRepository;
import ua.sumdu.traveler.repository.TravelPlanRepository;
import ua.sumdu.traveler.sharding.ShardExecutor;
import ua.sumdu.traveler.sharding.ShardIds;
import ua.sumdu.traveler.storage.PhotoStorage;

@Service
public class TravelPlanService {

    private static final Comparator<TravelPlan> PAGE_ORDER = Comparator
            .comparing((TravelPlan p) -> p.updatedAt().toInstant(), Comparator.reverseOrder())
            .thenComparing(p -> p.id().toString());

    private final TravelPlanRepository plans;
    private final LocationRepository locations;
    private final ShardExecutor shards;
    private final PhotoRepository photos;
    private final PhotoStorage storage;
    private final PlanCommands commands;
    private final EventStore store;
    private final EventSerializer serializer;
    private final PlanCache cache;

    public TravelPlanService(TravelPlanRepository plans, LocationRepository locations, ShardExecutor shards,
                             PhotoRepository photos, PhotoStorage storage, PlanCommands commands,
                             EventStore store, EventSerializer serializer, PlanCache cache) {
        this.plans = plans;
        this.locations = locations;
        this.shards = shards;
        this.photos = photos;
        this.storage = storage;
        this.commands = commands;
        this.store = store;
        this.serializer = serializer;
        this.cache = cache;
    }

    public List<TravelPlan> list(int page, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        int safePage = Math.max(1, page);
        int offset = (safePage - 1) * safeLimit;
        return shards.onAllShards(key -> plans.findPage(offset + safeLimit, 0)).values().stream()
                .flatMap(List::stream)
                .sorted(PAGE_ORDER)
                .skip(offset)
                .limit(safeLimit)
                .toList();
    }

    public TravelPlan get(UUID id) {
        return cache.get(id, () -> shards.inReadOnlyTransaction(id, () -> {
            TravelPlan plan = plans.findById(id).orElseThrow(() -> new NotFoundException("Travel plan not found"));
            return plan.withLocations(List.copyOf(locations.findByPlan(id)));
        }));
    }

    public TravelPlan create(CreatePlanRequest r) {
        UUID id = ShardIds.newPlanId();
        return commands.start(id, TravelPlanAggregate.create(r), () -> read(id));
    }

    public TravelPlan update(UUID id, UpdatePlanRequest r) {
        TravelPlanUpdated change = TravelPlanAggregate.planUpdate(r);
        return commands.execute(id, plan -> plan.update(r.getVersion(), change), () -> read(id));
    }

    public void delete(UUID id) {
        List<String> keys = new ArrayList<>();
        commands.execute(id, plan -> {
            keys.addAll(photos.keysByPlan(id));
            return plan.delete();
        }, () -> null);
        storage.deleteQuietly(keys);
    }

    public List<PlanEventView> history(UUID id) {
        List<StoredEvent> events = shards.inReadOnlyTransaction(id, () -> store.load(id));
        if (events.isEmpty()) {
            throw new NotFoundException("Travel plan not found");
        }
        return events.stream()
                .map(e -> new PlanEventView(e.streamVersion(), e.eventType(), e.occurredAt(), serializer.tree(e.payload())))
                .toList();
    }

    public TravelPlan stateAt(UUID id, int version) {
        List<StoredEvent> events = shards.inReadOnlyTransaction(id, () -> store.load(id, version));
        if (version < 1 || events.size() < version) {
            throw new NotFoundException("Travel plan version not found");
        }
        TravelPlanAggregate plan = PlanCommands.replay(id, events);
        if (!plan.exists()) {
            throw new NotFoundException("Travel plan was deleted at this version");
        }
        return plan.toPlanWithLocations();
    }

    private TravelPlan read(UUID id) {
        return plans.findById(id).orElseThrow(() -> new NotFoundException("Travel plan not found"));
    }
}
