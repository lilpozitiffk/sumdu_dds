package ua.sumdu.traveler.model;

import java.time.OffsetDateTime;

import com.fasterxml.jackson.databind.JsonNode;

public record PlanEventView(int streamVersion, String eventType, OffsetDateTime occurredAt, JsonNode data) {
}
