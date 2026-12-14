package ua.sumdu.traveler.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import ua.sumdu.traveler.api.dto.CreateLocationRequest;
import ua.sumdu.traveler.api.dto.UpdateLocationRequest;
import ua.sumdu.traveler.domain.TravelPlanAggregate;
import ua.sumdu.traveler.error.NotFoundException;
import ua.sumdu.traveler.model.Location;
import ua.sumdu.traveler.repository.LocationRepository;
import ua.sumdu.traveler.repository.PhotoRepository;
import ua.sumdu.traveler.sharding.ShardExecutor;
import ua.sumdu.traveler.sharding.ShardIds;
import ua.sumdu.traveler.storage.PhotoStorage;

@Service
public class LocationService {

    private final LocationRepository locations;
    private final ShardExecutor shards;
    private final PlanCommands commands;
    private final PhotoRepository photos;
    private final PhotoStorage storage;

    public LocationService(LocationRepository locations, ShardExecutor shards, PlanCommands commands,
                           PhotoRepository photos, PhotoStorage storage) {
        this.locations = locations;
        this.shards = shards;
        this.commands = commands;
        this.photos = photos;
        this.storage = storage;
    }

    public Location add(UUID planId, CreateLocationRequest r) {
        TravelPlanAggregate.checkTimes(r.getArrivalDate(), r.getDepartureDate());
        UUID id = ShardIds.newLocationId(planId);
        return commands.execute(planId, plan -> plan.addLocation(id, r), () -> read(id));
    }

    public Location update(UUID id, UpdateLocationRequest r) {
        UUID planId = planOf(id);
        return commands.execute(planId, plan -> plan.updateLocation(id, r), () -> read(id));
    }

    public void delete(UUID id) {
        UUID planId = planOf(id);
        List<String> keys = new ArrayList<>();
        commands.execute(planId, plan -> {
            keys.addAll(photos.keysByLocation(id));
            return plan.removeLocation(id);
        }, () -> null);
        storage.deleteQuietly(keys);
    }

    private UUID planOf(UUID locationId) {
        return shards.inShard(locationId, () -> locations.findPlanId(locationId))
                .orElseThrow(() -> new NotFoundException("Location not found"));
    }

    private Location read(UUID id) {
        return locations.findById(id).orElseThrow(() -> new NotFoundException("Location not found"));
    }
}
