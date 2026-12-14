package ua.sumdu.traveler.eventstore;

import java.time.OffsetDateTime;
import java.util.UUID;

import ua.sumdu.traveler.domain.PlanEvent;

public record StoredEvent(UUID streamId, int streamVersion, String eventType, PlanEvent event, String payload,
                          OffsetDateTime occurredAt) {
}
