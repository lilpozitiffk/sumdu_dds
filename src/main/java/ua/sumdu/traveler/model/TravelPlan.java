package ua.sumdu.traveler.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

public record TravelPlan(
        UUID id,
        String title,
        String description,
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal budget,
        String currency,
        Boolean isPublic,
        int version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer locationCount,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<Location> locations) {

    public TravelPlan withLocations(List<Location> list) {
        return new TravelPlan(id, title, description, startDate, endDate, budget, currency, isPublic,
                version, createdAt, updatedAt, null, list);
    }
}
