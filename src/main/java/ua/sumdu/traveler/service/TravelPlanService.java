package ua.sumdu.traveler.service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import ua.sumdu.traveler.api.dto.CreatePlanRequest;
import ua.sumdu.traveler.cache.PlanCache;
import ua.sumdu.traveler.api.dto.UpdatePlanRequest;
import ua.sumdu.traveler.error.NotFoundException;
import ua.sumdu.traveler.error.ValidationException;
import ua.sumdu.traveler.error.VersionConflictException;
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
    private final PlanCache cache;
    private final PhotoRepository photos;
    private final PhotoStorage storage;

    public TravelPlanService(TravelPlanRepository plans, LocationRepository locations, ShardExecutor shards,
                             PlanCache cache, PhotoRepository photos, PhotoStorage storage) {
        this.plans = plans;
        this.locations = locations;
        this.shards = shards;
        this.cache = cache;
        this.photos = photos;
        this.storage = storage;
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
        return cache.get(id, () -> shards.inReadOnlyTransaction(id, () -> load(id)));
    }

    private TravelPlan load(UUID id) {
        TravelPlan plan = plans.findById(id).orElseThrow(() -> new NotFoundException("Travel plan not found"));
        return plan.withLocations(List.copyOf(locations.findByPlan(id)));
    }

    public TravelPlan create(CreatePlanRequest r) {
        checkDates(r.getStartDate(), r.getEndDate());
        UUID id = ShardIds.newPlanId();
        return shards.inShard(id, () -> plans.insert(id, r));
    }

    public TravelPlan update(UUID id, UpdatePlanRequest r) {
        return shards.inTransaction(id, () -> doUpdate(id, r));
    }

    private TravelPlan doUpdate(UUID id, UpdatePlanRequest r) {
        Map<String, Object> columns = new LinkedHashMap<>();
        if (r.has("title")) {
            if (r.getTitle() == null) {
                throw new ValidationException("Title must not be null");
            }
            columns.put("title", r.getTitle().trim());
        }
        if (r.has("description")) {
            columns.put("description", r.getDescription());
        }
        if (r.has("start_date")) {
            columns.put("start_date", r.getStartDate());
        }
        if (r.has("end_date")) {
            columns.put("end_date", r.getEndDate());
        }
        if (r.has("budget")) {
            columns.put("budget", r.getBudget());
        }
        if (r.has("currency")) {
            if (r.getCurrency() == null) {
                throw new ValidationException("Currency must not be null");
            }
            columns.put("currency", r.getCurrency());
        }
        if (r.has("is_public")) {
            if (r.getIsPublic() == null) {
                throw new ValidationException("is_public must not be null");
            }
            columns.put("is_public", r.getIsPublic());
        }
        checkDates(r.getStartDate(), r.getEndDate());

        cache.invalidate(id);
        return plans.updateIfVersion(id, r.getVersion(), columns).orElseThrow(() -> {
            Integer current = plans.findVersion(id).orElseThrow(() -> new NotFoundException("Travel plan not found"));
            return new VersionConflictException("travel plan was modified by another user", current);
        });
    }

    public void delete(UUID id) {
        cache.invalidate(id);
        List<String> keys = shards.inTransaction(id, () -> {
            List<String> photoKeys = photos.keysByPlan(id);
            if (!plans.delete(id)) {
                throw new NotFoundException("Travel plan not found");
            }
            return photoKeys;
        });
        storage.deleteQuietly(keys);
    }

    private static void checkDates(LocalDate start, LocalDate end) {
        if (start != null && end != null && end.isBefore(start)) {
            throw new ValidationException("End date must be after start date");
        }
    }
}
