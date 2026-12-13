package ua.sumdu.traveler.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record Location(
        UUID id,
        UUID travelPlanId,
        String name,
        String address,
        BigDecimal latitude,
        BigDecimal longitude,
        int visitOrder,
        OffsetDateTime arrivalDate,
        OffsetDateTime departureDate,
        BigDecimal budget,
        String notes,
        int version,
        OffsetDateTime createdAt) {
}
