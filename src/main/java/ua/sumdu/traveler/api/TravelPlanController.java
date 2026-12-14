package ua.sumdu.traveler.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ua.sumdu.traveler.api.dto.CreateLocationRequest;
import ua.sumdu.traveler.api.dto.CreatePlanRequest;
import ua.sumdu.traveler.api.dto.UpdatePlanRequest;
import ua.sumdu.traveler.model.Location;
import ua.sumdu.traveler.model.PlanEventView;
import ua.sumdu.traveler.model.TravelPlan;
import ua.sumdu.traveler.service.LocationService;
import ua.sumdu.traveler.service.TravelPlanService;

@RestController
@RequestMapping("/api/travel-plans")
public class TravelPlanController {

    private final TravelPlanService plans;
    private final LocationService locations;

    public TravelPlanController(TravelPlanService plans, LocationService locations) {
        this.plans = plans;
        this.locations = locations;
    }

    @GetMapping
    public List<TravelPlan> list(@RequestParam(defaultValue = "1") int page,
                                 @RequestParam(defaultValue = "20") int limit) {
        return plans.list(page, limit);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TravelPlan create(@Valid @RequestBody CreatePlanRequest request) {
        return plans.create(request);
    }

    @GetMapping("/{id}")
    public TravelPlan get(@PathVariable UUID id) {
        return plans.get(id);
    }

    @PutMapping("/{id}")
    public TravelPlan update(@PathVariable UUID id, @Valid @RequestBody UpdatePlanRequest request) {
        return plans.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        plans.delete(id);
    }

    @GetMapping("/{id}/history")
    public List<PlanEventView> history(@PathVariable UUID id) {
        return plans.history(id);
    }

    @GetMapping("/{id}/history/{version}")
    public TravelPlan stateAt(@PathVariable UUID id, @PathVariable int version) {
        return plans.stateAt(id, version);
    }

    @PostMapping("/{id}/locations")
    @ResponseStatus(HttpStatus.CREATED)
    public Location addLocation(@PathVariable UUID id, @Valid @RequestBody CreateLocationRequest request) {
        return locations.add(id, request);
    }
}
