package ua.sumdu.traveler.service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;

import ua.sumdu.traveler.cache.PlanCache;
import ua.sumdu.traveler.domain.PlanEvent;
import ua.sumdu.traveler.domain.TravelPlanAggregate;
import ua.sumdu.traveler.error.NotFoundException;
import ua.sumdu.traveler.eventstore.EventStore;
import ua.sumdu.traveler.eventstore.StoredEvent;
import ua.sumdu.traveler.projection.PlanProjector;
import ua.sumdu.traveler.sharding.ShardExecutor;

@Component
public class PlanCommands {

    private final ShardExecutor shards;
    private final EventStore store;
    private final PlanProjector projector;
    private final PlanCache cache;

    public PlanCommands(ShardExecutor shards, EventStore store, PlanProjector projector, PlanCache cache) {
        this.shards = shards;
        this.store = store;
        this.projector = projector;
        this.cache = cache;
    }

    public <T> T start(UUID planId, List<PlanEvent> events, Supplier<T> result) {
        return shards.inTransaction(planId, () -> {
            TravelPlanAggregate plan = new TravelPlanAggregate(planId);
            commit(plan, 0, events);
            return result.get();
        });
    }

    public <T> T execute(UUID planId, Function<TravelPlanAggregate, List<PlanEvent>> decide, Supplier<T> result) {
        return shards.inTransaction(planId, () -> {
            int version = store.lockStream(planId).orElseThrow(() -> new NotFoundException("Travel plan not found"));
            TravelPlanAggregate plan = replay(planId, store.load(planId));
            if (!plan.exists()) {
                throw new NotFoundException("Travel plan not found");
            }
            List<PlanEvent> events = decide.apply(plan);
            if (!events.isEmpty()) {
                commit(plan, version, events);
            }
            return result.get();
        });
    }

    public static TravelPlanAggregate replay(UUID planId, List<StoredEvent> history) {
        TravelPlanAggregate plan = new TravelPlanAggregate(planId);
        for (StoredEvent e : history) {
            plan.apply(e.event(), e.occurredAt());
        }
        plan.clearChanges();
        return plan;
    }

    private void commit(TravelPlanAggregate plan, int expectedVersion, List<PlanEvent> events) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
        for (PlanEvent e : events) {
            plan.apply(e, now);
        }
        cache.invalidate(plan.id());
        store.append(plan.id(), expectedVersion, events, now);
        projector.project(plan);
    }
}
