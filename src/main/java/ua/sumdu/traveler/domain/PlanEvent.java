package ua.sumdu.traveler.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public sealed interface PlanEvent {

    record TravelPlanCreated(String title, String description, LocalDate startDate, LocalDate endDate,
                             BigDecimal budget, String currency, boolean isPublic) implements PlanEvent {
    }

    record TravelPlanUpdated(List<String> changed, String title, String description, LocalDate startDate,
                             LocalDate endDate, BigDecimal budget, String currency, Boolean isPublic) implements PlanEvent {
    }

    record TravelPlanDeleted() implements PlanEvent {
    }

    record LocationAdded(UUID locationId, String name, String address, BigDecimal latitude, BigDecimal longitude,
                         int visitOrder, OffsetDateTime arrivalDate, OffsetDateTime departureDate,
                         BigDecimal budget, String notes) implements PlanEvent {
    }

    record LocationUpdated(UUID locationId, List<String> changed, String name, String address, BigDecimal latitude,
                           BigDecimal longitude, OffsetDateTime arrivalDate, OffsetDateTime departureDate,
                           BigDecimal budget, String notes, Integer visitOrder) implements PlanEvent {
    }

    record LocationRemoved(UUID locationId) implements PlanEvent {
    }

    record TravelPlanImported(String title, String description, LocalDate startDate, LocalDate endDate,
                              BigDecimal budget, String currency, boolean isPublic, int version,
                              OffsetDateTime createdAt, OffsetDateTime updatedAt,
                              List<ImportedLocation> locations) implements PlanEvent {
    }

    record ImportedLocation(UUID locationId, String name, String address, BigDecimal latitude, BigDecimal longitude,
                            int visitOrder, OffsetDateTime arrivalDate, OffsetDateTime departureDate,
                            BigDecimal budget, String notes, int version, OffsetDateTime createdAt) {
    }
}
