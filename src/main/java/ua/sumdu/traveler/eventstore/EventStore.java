package ua.sumdu.traveler.eventstore;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import ua.sumdu.traveler.domain.PlanEvent;

@Repository
public class EventStore {

    private final JdbcClient jdbc;
    private final EventSerializer serializer;

    public EventStore(JdbcClient jdbc, EventSerializer serializer) {
        this.jdbc = jdbc;
        this.serializer = serializer;
    }

    public Optional<Integer> lockStream(UUID streamId) {
        return jdbc.sql("SELECT version FROM event_streams WHERE stream_id = :id FOR UPDATE")
                .param("id", streamId)
                .query(Integer.class)
                .optional();
    }

    public List<StoredEvent> load(UUID streamId) {
        return load(streamId, Integer.MAX_VALUE);
    }

    public List<StoredEvent> load(UUID streamId, int upToVersion) {
        return jdbc.sql("""
                        SELECT stream_id, stream_version, event_type, payload::text AS payload, occurred_at
                        FROM events
                        WHERE stream_id = :id AND stream_version <= :upTo
                        ORDER BY stream_version
                        """)
                .param("id", streamId)
                .param("upTo", upToVersion)
                .query((rs, n) -> new StoredEvent(
                        rs.getObject("stream_id", UUID.class),
                        rs.getInt("stream_version"),
                        rs.getString("event_type"),
                        serializer.read(rs.getString("event_type"), rs.getString("payload")),
                        rs.getString("payload"),
                        rs.getObject("occurred_at", OffsetDateTime.class)))
                .list();
    }

    public void append(UUID streamId, int expectedVersion, List<PlanEvent> events, OffsetDateTime at) {
        int newVersion = expectedVersion + events.size();
        if (expectedVersion == 0) {
            jdbc.sql("INSERT INTO event_streams (stream_id, version, updated_at) VALUES (:id, :version, :at)")
                    .param("id", streamId)
                    .param("version", newVersion)
                    .param("at", at)
                    .update();
        } else {
            int updated = jdbc.sql("""
                            UPDATE event_streams SET version = :version, updated_at = :at
                            WHERE stream_id = :id AND version = :expected
                            """)
                    .param("id", streamId)
                    .param("version", newVersion)
                    .param("at", at)
                    .param("expected", expectedVersion)
                    .update();
            if (updated == 0) {
                throw new IllegalStateException("Stream " + streamId + " changed concurrently");
            }
        }
        int v = expectedVersion;
        for (PlanEvent event : events) {
            v++;
            jdbc.sql("""
                            INSERT INTO events (stream_id, stream_version, event_type, payload, occurred_at)
                            VALUES (:id, :version, :type, CAST(:payload AS jsonb), :at)
                            """)
                    .param("id", streamId)
                    .param("version", v)
                    .param("type", serializer.typeOf(event))
                    .param("payload", serializer.write(event))
                    .param("at", at)
                    .update();
        }
    }

    public List<UUID> streamIds() {
        return jdbc.sql("SELECT stream_id FROM event_streams ORDER BY stream_id")
                .query(UUID.class)
                .list();
    }
}
