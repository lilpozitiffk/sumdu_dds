package ua.sumdu.traveler.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import ua.sumdu.traveler.api.dto.CreateLocationRequest;
import ua.sumdu.traveler.api.dto.CreatePlanRequest;
import ua.sumdu.traveler.api.dto.UpdateLocationRequest;
import ua.sumdu.traveler.api.dto.UpdatePlanRequest;
import ua.sumdu.traveler.domain.PlanEvent.ImportedLocation;
import ua.sumdu.traveler.domain.PlanEvent.LocationAdded;
import ua.sumdu.traveler.domain.PlanEvent.LocationRemoved;
import ua.sumdu.traveler.domain.PlanEvent.LocationUpdated;
import ua.sumdu.traveler.domain.PlanEvent.TravelPlanCreated;
import ua.sumdu.traveler.domain.PlanEvent.TravelPlanDeleted;
import ua.sumdu.traveler.domain.PlanEvent.TravelPlanImported;
import ua.sumdu.traveler.domain.PlanEvent.TravelPlanUpdated;
import ua.sumdu.traveler.error.NotFoundException;
import ua.sumdu.traveler.error.ValidationException;
import ua.sumdu.traveler.error.VersionConflictException;
import ua.sumdu.traveler.model.Location;
import ua.sumdu.traveler.model.TravelPlan;

public class TravelPlanAggregate {

    private final UUID id;
    private int streamVersion;
    private boolean exists;
    private boolean deleted;

    private String title;
    private String description;
    private LocalDate startDate;
    private LocalDate endDate;
    private BigDecimal budget;
    private String currency;
    private boolean isPublic;
    private int version;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    private final Map<UUID, LocationState> locations = new LinkedHashMap<>();

    private boolean planChanged;
    private final Set<UUID> changedLocations = new LinkedHashSet<>();
    private final Set<UUID> removedLocations = new LinkedHashSet<>();

    public TravelPlanAggregate(UUID id) {
        this.id = id;
    }

    public static List<PlanEvent> create(CreatePlanRequest r) {
        checkDates(r.getStartDate(), r.getEndDate());
        return List.of(new TravelPlanCreated(r.getTitle().trim(), r.getDescription(), r.getStartDate(), r.getEndDate(),
                r.getBudget(), r.getCurrency() == null ? "USD" : r.getCurrency(),
                r.getIsPublic() != null && r.getIsPublic()));
    }

    public static TravelPlanUpdated planUpdate(UpdatePlanRequest r) {
        List<String> changed = new ArrayList<>();
        String newTitle = null;
        if (r.has("title")) {
            if (r.getTitle() == null) {
                throw new ValidationException("Title must not be null");
            }
            newTitle = r.getTitle().trim();
            changed.add("title");
        }
        if (r.has("description")) {
            changed.add("description");
        }
        if (r.has("start_date")) {
            changed.add("start_date");
        }
        if (r.has("end_date")) {
            changed.add("end_date");
        }
        if (r.has("budget")) {
            changed.add("budget");
        }
        if (r.has("currency")) {
            if (r.getCurrency() == null) {
                throw new ValidationException("Currency must not be null");
            }
            changed.add("currency");
        }
        if (r.has("is_public")) {
            if (r.getIsPublic() == null) {
                throw new ValidationException("is_public must not be null");
            }
            changed.add("is_public");
        }
        checkDates(r.getStartDate(), r.getEndDate());
        return new TravelPlanUpdated(changed, newTitle, r.getDescription(), r.getStartDate(), r.getEndDate(),
                r.getBudget(), r.getCurrency(), r.getIsPublic());
    }

    public List<PlanEvent> update(int expectedVersion, TravelPlanUpdated change) {
        if (version != expectedVersion) {
            throw new VersionConflictException("travel plan was modified by another user", version);
        }
        LocalDate start = change.changed().contains("start_date") ? change.startDate() : startDate;
        LocalDate end = change.changed().contains("end_date") ? change.endDate() : endDate;
        checkDates(start, end);
        return List.of(change);
    }

    public List<PlanEvent> addLocation(UUID locationId, CreateLocationRequest r) {
        return List.of(new LocationAdded(locationId, r.getName().trim(), r.getAddress(), r.getLatitude(),
                r.getLongitude(), maxOrder() + 1, r.getArrivalDate(), r.getDepartureDate(), r.getBudget(),
                r.getNotes()));
    }

    public List<PlanEvent> updateLocation(UUID locationId, UpdateLocationRequest r) {
        LocationState current = locations.get(locationId);
        if (current == null) {
            throw new NotFoundException("Location not found");
        }
        if (current.version != r.getVersion()) {
            throw new VersionConflictException("location was modified by another user", current.version);
        }
        OffsetDateTime arrival = r.has("arrival_date") ? r.getArrivalDate() : current.arrivalDate;
        OffsetDateTime departure = r.has("departure_date") ? r.getDepartureDate() : current.departureDate;
        checkTimes(arrival, departure);

        List<String> changed = new ArrayList<>();
        String newName = null;
        if (r.has("name")) {
            if (r.getName() == null) {
                throw new ValidationException("Name must not be null");
            }
            newName = r.getName().trim();
            changed.add("name");
        }
        for (String field : List.of("address", "latitude", "longitude", "arrival_date", "departure_date", "budget", "notes")) {
            if (r.has(field)) {
                changed.add(field);
            }
        }
        Integer target = null;
        if (r.has("visit_order")) {
            if (r.getVisitOrder() == null) {
                throw new ValidationException("Visit order must not be null");
            }
            target = Math.min(r.getVisitOrder(), maxOrder());
            changed.add("visit_order");
        }
        if (changed.isEmpty()) {
            return List.of();
        }
        return List.of(new LocationUpdated(locationId, changed, newName, r.getAddress(), r.getLatitude(),
                r.getLongitude(), r.getArrivalDate(), r.getDepartureDate(), r.getBudget(), r.getNotes(), target));
    }

    public List<PlanEvent> removeLocation(UUID locationId) {
        if (!locations.containsKey(locationId)) {
            throw new NotFoundException("Location not found");
        }
        return List.of(new LocationRemoved(locationId));
    }

    public List<PlanEvent> delete() {
        return List.of(new TravelPlanDeleted());
    }

    public void apply(PlanEvent event, OffsetDateTime at) {
        streamVersion++;
        switch (event) {
            case TravelPlanCreated e -> {
                exists = true;
                title = e.title();
                description = e.description();
                startDate = e.startDate();
                endDate = e.endDate();
                budget = e.budget();
                currency = e.currency();
                isPublic = e.isPublic();
                version = 1;
                createdAt = at;
                updatedAt = at;
                planChanged = true;
            }
            case TravelPlanImported e -> {
                exists = true;
                title = e.title();
                description = e.description();
                startDate = e.startDate();
                endDate = e.endDate();
                budget = e.budget();
                currency = e.currency();
                isPublic = e.isPublic();
                version = e.version();
                createdAt = e.createdAt();
                updatedAt = e.updatedAt();
                planChanged = true;
                if (e.locations() != null) {
                    for (ImportedLocation l : e.locations()) {
                        LocationState s = new LocationState(l.locationId(), l.createdAt());
                        s.name = l.name();
                        s.address = l.address();
                        s.latitude = l.latitude();
                        s.longitude = l.longitude();
                        s.visitOrder = l.visitOrder();
                        s.arrivalDate = l.arrivalDate();
                        s.departureDate = l.departureDate();
                        s.budget = l.budget();
                        s.notes = l.notes();
                        s.version = l.version();
                        locations.put(s.id, s);
                        changedLocations.add(s.id);
                    }
                }
            }
            case TravelPlanUpdated e -> {
                Set<String> f = Set.copyOf(e.changed());
                if (f.contains("title")) {
                    title = e.title();
                }
                if (f.contains("description")) {
                    description = e.description();
                }
                if (f.contains("start_date")) {
                    startDate = e.startDate();
                }
                if (f.contains("end_date")) {
                    endDate = e.endDate();
                }
                if (f.contains("budget")) {
                    budget = e.budget();
                }
                if (f.contains("currency")) {
                    currency = e.currency();
                }
                if (f.contains("is_public")) {
                    isPublic = e.isPublic();
                }
                version++;
                updatedAt = at;
                planChanged = true;
            }
            case TravelPlanDeleted e -> {
                deleted = true;
                removedLocations.addAll(locations.keySet());
                changedLocations.clear();
                locations.clear();
            }
            case LocationAdded e -> {
                LocationState s = new LocationState(e.locationId(), at);
                s.name = e.name();
                s.address = e.address();
                s.latitude = e.latitude();
                s.longitude = e.longitude();
                s.visitOrder = e.visitOrder();
                s.arrivalDate = e.arrivalDate();
                s.departureDate = e.departureDate();
                s.budget = e.budget();
                s.notes = e.notes();
                s.version = 1;
                locations.put(s.id, s);
                changedLocations.add(s.id);
            }
            case LocationUpdated e -> applyLocationUpdate(e);
            case LocationRemoved e -> {
                locations.remove(e.locationId());
                changedLocations.remove(e.locationId());
                removedLocations.add(e.locationId());
            }
        }
    }

    private void applyLocationUpdate(LocationUpdated e) {
        LocationState s = locations.get(e.locationId());
        Set<String> f = Set.copyOf(e.changed());
        if (f.contains("visit_order")) {
            moveTo(s, e.visitOrder());
        }
        if (f.contains("name")) {
            s.name = e.name();
        }
        if (f.contains("address")) {
            s.address = e.address();
        }
        if (f.contains("latitude")) {
            s.latitude = e.latitude();
        }
        if (f.contains("longitude")) {
            s.longitude = e.longitude();
        }
        if (f.contains("arrival_date")) {
            s.arrivalDate = e.arrivalDate();
        }
        if (f.contains("departure_date")) {
            s.departureDate = e.departureDate();
        }
        if (f.contains("budget")) {
            s.budget = e.budget();
        }
        if (f.contains("notes")) {
            s.notes = e.notes();
        }
        s.version++;
        changedLocations.add(s.id);
    }

    private void moveTo(LocationState s, int target) {
        int from = s.visitOrder;
        for (LocationState other : locations.values()) {
            if (other == s) {
                continue;
            }
            if (target > from && other.visitOrder >= from + 1 && other.visitOrder <= target) {
                other.visitOrder--;
                other.version++;
                changedLocations.add(other.id);
            } else if (target < from && other.visitOrder >= target && other.visitOrder <= from - 1) {
                other.visitOrder++;
                other.version++;
                changedLocations.add(other.id);
            }
        }
        s.visitOrder = target;
    }

    private int maxOrder() {
        return locations.values().stream().mapToInt(l -> l.visitOrder).max().orElse(0);
    }

    public static void checkDates(LocalDate start, LocalDate end) {
        if (start != null && end != null && end.isBefore(start)) {
            throw new ValidationException("End date must be after start date");
        }
    }

    public static void checkTimes(OffsetDateTime arrival, OffsetDateTime departure) {
        if (arrival != null && departure != null && departure.isBefore(arrival)) {
            throw new ValidationException("Departure date must be after arrival date");
        }
    }

    public void clearChanges() {
        planChanged = false;
        changedLocations.clear();
        removedLocations.clear();
    }

    public UUID id() {
        return id;
    }

    public int streamVersion() {
        return streamVersion;
    }

    public boolean exists() {
        return exists && !deleted;
    }

    public boolean deleted() {
        return deleted;
    }

    public boolean planChanged() {
        return planChanged;
    }

    public Set<UUID> changedLocations() {
        return changedLocations;
    }

    public Set<UUID> removedLocations() {
        return removedLocations;
    }

    public Collection<UUID> locationIds() {
        return locations.keySet();
    }

    public TravelPlan toPlan() {
        return new TravelPlan(id, title, description, startDate, endDate, budget, currency, isPublic, version,
                createdAt, updatedAt, null, null);
    }

    public Location toLocation(UUID locationId) {
        LocationState s = locations.get(locationId);
        return new Location(s.id, id, s.name, s.address, s.latitude, s.longitude, s.visitOrder, s.arrivalDate,
                s.departureDate, s.budget, s.notes, s.version, s.createdAt);
    }

    public TravelPlan toPlanWithLocations() {
        List<Location> list = locations.values().stream()
                .sorted(Comparator.comparingInt(l -> l.visitOrder))
                .map(l -> toLocation(l.id))
                .toList();
        return toPlan().withLocations(list);
    }

    private static final class LocationState {
        private final UUID id;
        private final OffsetDateTime createdAt;
        private String name;
        private String address;
        private BigDecimal latitude;
        private BigDecimal longitude;
        private int visitOrder;
        private OffsetDateTime arrivalDate;
        private OffsetDateTime departureDate;
        private BigDecimal budget;
        private String notes;
        private int version;

        private LocationState(UUID id, OffsetDateTime createdAt) {
            this.id = id;
            this.createdAt = createdAt;
        }
    }
}
