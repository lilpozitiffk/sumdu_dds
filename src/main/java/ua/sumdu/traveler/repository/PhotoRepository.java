package ua.sumdu.traveler.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import ua.sumdu.traveler.model.Photo;

@Repository
public class PhotoRepository {

    private final JdbcClient jdbc;

    public PhotoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Photo insertPending(UUID id, UUID locationId, String key, String contentType, long size) {
        return jdbc.sql("""
                        INSERT INTO photos (id, location_id, object_key, content_type, size_bytes)
                        VALUES (:id, :locationId, :key, :contentType, :size)
                        RETURNING *
                        """)
                .param("id", id)
                .param("locationId", locationId)
                .param("key", key)
                .param("contentType", contentType)
                .param("size", size)
                .query((rs, n) -> map(rs))
                .single();
    }

    public Optional<Photo> findById(UUID id) {
        return jdbc.sql("SELECT * FROM photos WHERE id = :id")
                .param("id", id)
                .query((rs, n) -> map(rs))
                .optional();
    }

    public Optional<Photo> findForUpdate(UUID id) {
        return jdbc.sql("SELECT * FROM photos WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query((rs, n) -> map(rs))
                .optional();
    }

    public Photo markUploaded(UUID id) {
        return jdbc.sql("UPDATE photos SET status = 'uploaded', uploaded_at = CURRENT_TIMESTAMP WHERE id = :id RETURNING *")
                .param("id", id)
                .query((rs, n) -> map(rs))
                .single();
    }

    public List<Photo> findUploadedByLocation(UUID locationId) {
        return jdbc.sql("SELECT * FROM photos WHERE location_id = :locationId AND status = 'uploaded' ORDER BY created_at, id")
                .param("locationId", locationId)
                .query((rs, n) -> map(rs))
                .list();
    }

    public Optional<String> deleteReturningKey(UUID id) {
        return jdbc.sql("DELETE FROM photos WHERE id = :id RETURNING object_key")
                .param("id", id)
                .query(String.class)
                .optional();
    }

    public List<String> keysByLocation(UUID locationId) {
        return jdbc.sql("SELECT object_key FROM photos WHERE location_id = :locationId")
                .param("locationId", locationId)
                .query(String.class)
                .list();
    }

    public List<String> keysByPlan(UUID planId) {
        return jdbc.sql("""
                        SELECT p.object_key FROM photos p JOIN locations l ON l.id = p.location_id
                        WHERE l.travel_plan_id = :planId
                        """)
                .param("planId", planId)
                .query(String.class)
                .list();
    }

    public List<Photo> lockStalePending(OffsetDateTime before, int limit) {
        return jdbc.sql("""
                        SELECT * FROM photos WHERE status = 'pending' AND created_at < :before
                        ORDER BY created_at LIMIT :limit FOR UPDATE SKIP LOCKED
                        """)
                .param("before", before)
                .param("limit", limit)
                .query((rs, n) -> map(rs))
                .list();
    }

    public int deleteByIds(List<UUID> ids) {
        if (ids.isEmpty()) {
            return 0;
        }
        return jdbc.sql("DELETE FROM photos WHERE id IN (:ids)").param("ids", ids).update();
    }

    private static Photo map(ResultSet rs) throws SQLException {
        return new Photo(
                rs.getObject("id", UUID.class),
                rs.getObject("location_id", UUID.class),
                rs.getString("object_key"),
                rs.getString("content_type"),
                rs.getLong("size_bytes"),
                rs.getString("status"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("uploaded_at", OffsetDateTime.class),
                null);
    }
}
