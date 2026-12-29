package ua.sumdu.traveler.service;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import ua.sumdu.traveler.api.dto.CreateLocationRequest;
import ua.sumdu.traveler.api.dto.UpdateLocationRequest;
import ua.sumdu.traveler.cache.PlanCache;
import ua.sumdu.traveler.error.NotFoundException;
import ua.sumdu.traveler.error.ValidationException;
import ua.sumdu.traveler.error.VersionConflictException;
import ua.sumdu.traveler.model.Location;
import ua.sumdu.traveler.repository.LocationRepository;
import ua.sumdu.traveler.repository.PhotoRepository;
import ua.sumdu.traveler.repository.TravelPlanRepository;
import ua.sumdu.traveler.sharding.ShardExecutor;
import ua.sumdu.traveler.sharding.ShardIds;
import ua.sumdu.traveler.storage.PhotoStorage;

@Service
public class LocationService {

    private final LocationRepository locations;
    private final TravelPlanRepository plans;
    private final ShardExecutor shards;
    private final PlanCache cache;
    private final PhotoRepository photos;
    private final PhotoStorage storage;

    public LocationService(LocationRepository locations, TravelPlanRepository plans, ShardExecutor shards,
                           PlanCache cache, PhotoRepository photos, PhotoStorage storage) {
        this.locations = locations;
        this.plans = plans;
        this.shards = shards;
        this.cache = cache;
        this.photos = photos;
        this.storage = storage;
    }

    public Location add(UUID planId, CreateLocationRequest r) {
        checkTimes(r.getArrivalDate(), r.getDepartureDate());
        return shards.inTransaction(planId, () -> {
            if (!plans.lockForUpdate(planId)) {
                throw new NotFoundException("Travel plan not found");
            }
            cache.invalidate(planId);
            return locations.insertNext(ShardIds.newLocationId(planId), planId, r);
        });
    }

    public Location update(UUID id, UpdateLocationRequest r) {
        return shards.inTransaction(id, () -> doUpdate(id, r));
    }

    private Location doUpdate(UUID id, UpdateLocationRequest r) {
        UUID planId = locations.findPlanId(id).orElseThrow(() -> new NotFoundException("Location not found"));
        cache.invalidate(planId);
        if (r.has("visit_order")) {
            plans.lockForUpdate(planId);
        }
        Location current = locations.findForUpdate(id).orElseThrow(() -> new NotFoundException("Location not found"));
        if (current.version() != r.getVersion()) {
            throw new VersionConflictException("location was modified by another user", current.version());
        }

        OffsetDateTime arrival = r.has("arrival_date") ? r.getArrivalDate() : current.arrivalDate();
        OffsetDateTime departure = r.has("departure_date") ? r.getDepartureDate() : current.departureDate();
        checkTimes(arrival, departure);

        Map<String, Object> columns = new LinkedHashMap<>();
        if (r.has("name")) {
            if (r.getName() == null) {
                throw new ValidationException("Name must not be null");
            }
            columns.put("name", r.getName().trim());
        }
        if (r.has("address")) {
            columns.put("address", r.getAddress());
        }
        if (r.has("latitude")) {
            columns.put("latitude", r.getLatitude());
        }
        if (r.has("longitude")) {
            columns.put("longitude", r.getLongitude());
        }
        if (r.has("arrival_date")) {
            columns.put("arrival_date", r.getArrivalDate());
        }
        if (r.has("departure_date")) {
            columns.put("departure_date", r.getDepartureDate());
        }
        if (r.has("budget")) {
            columns.put("budget", r.getBudget());
        }
        if (r.has("notes")) {
            columns.put("notes", r.getNotes());
        }
        if (r.has("visit_order")) {
            if (r.getVisitOrder() == null) {
                throw new ValidationException("Visit order must not be null");
            }
            int target = moveTo(current, r.getVisitOrder());
            columns.put("visit_order", target);
        }
        if (columns.isEmpty()) {
            return current;
        }
        return locations.update(id, columns);
    }

    public void delete(UUID id) {
        List<String> keys = shards.inTransaction(id, () -> {
            locations.findPlanId(id).ifPresent(cache::invalidate);
            List<String> photoKeys = photos.keysByLocation(id);
            if (!locations.delete(id)) {
                throw new NotFoundException("Location not found");
            }
            return photoKeys;
        });
        storage.deleteQuietly(keys);
    }

    private int moveTo(Location current, int requested) {
        int target = Math.min(requested, locations.maxOrder(current.travelPlanId()));
        int from = current.visitOrder();
        if (target > from) {
            locations.shiftOrders(current.travelPlanId(), current.id(), from + 1, target, -1);
        } else if (target < from) {
            locations.shiftOrders(current.travelPlanId(), current.id(), target, from - 1, 1);
        }
        return target;
    }

    private static void checkTimes(OffsetDateTime arrival, OffsetDateTime departure) {
        if (arrival != null && departure != null && departure.isBefore(arrival)) {
            throw new ValidationException("Departure date must be after arrival date");
        }
    }
}
