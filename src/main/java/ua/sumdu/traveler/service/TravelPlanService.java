package ua.sumdu.traveler.service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import ua.sumdu.traveler.api.dto.CreatePlanRequest;
import ua.sumdu.traveler.cache.PlanCache;
import ua.sumdu.traveler.api.dto.UpdatePlanRequest;
import ua.sumdu.traveler.error.NotFoundException;
import ua.sumdu.traveler.error.ValidationException;
import ua.sumdu.traveler.error.VersionConflictException;
import ua.sumdu.traveler.model.TravelPlan;
import ua.sumdu.traveler.repository.LocationRepository;
import ua.sumdu.traveler.repository.TravelPlanRepository;

@Service
public class TravelPlanService {

    private final TravelPlanRepository plans;
    private final LocationRepository locations;
    private final PlanCache cache;
    private final TransactionTemplate readOnly;

    public TravelPlanService(TravelPlanRepository plans, LocationRepository locations, PlanCache cache,
                             PlatformTransactionManager transactions) {
        this.plans = plans;
        this.locations = locations;
        this.cache = cache;
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
    }

    public List<TravelPlan> list(int page, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        int safePage = Math.max(1, page);
        return plans.findPage(safeLimit, (safePage - 1) * safeLimit);
    }

    public TravelPlan get(UUID id) {
        return cache.get(id, () -> readOnly.execute(status -> load(id)));
    }

    private TravelPlan load(UUID id) {
        TravelPlan plan = plans.findById(id).orElseThrow(() -> new NotFoundException("Travel plan not found"));
        return plan.withLocations(List.copyOf(locations.findByPlan(id)));
    }

    public TravelPlan create(CreatePlanRequest r) {
        checkDates(r.getStartDate(), r.getEndDate());
        return plans.insert(r);
    }

    @Transactional
    public TravelPlan update(UUID id, UpdatePlanRequest r) {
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

    @Transactional
    public void delete(UUID id) {
        cache.invalidate(id);
        if (!plans.delete(id)) {
            throw new NotFoundException("Travel plan not found");
        }
    }

    private static void checkDates(LocalDate start, LocalDate end) {
        if (start != null && end != null && end.isBefore(start)) {
            throw new ValidationException("End date must be after start date");
        }
    }
}
