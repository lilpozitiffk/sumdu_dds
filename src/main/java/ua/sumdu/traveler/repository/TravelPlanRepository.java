package ua.sumdu.traveler.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import ua.sumdu.traveler.api.dto.CreatePlanRequest;
import ua.sumdu.traveler.model.TravelPlan;

@Repository
public class TravelPlanRepository {

    private final JdbcClient jdbc;

    public TravelPlanRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<TravelPlan> findPage(int limit, int offset) {
        return jdbc.sql("""
                        SELECT p.*, (SELECT COUNT(*) FROM locations l WHERE l.travel_plan_id = p.id) AS location_count
                        FROM travel_plans p
                        ORDER BY p.updated_at DESC, p.id
                        LIMIT :limit OFFSET :offset
                        """)
                .param("limit", limit)
                .param("offset", offset)
                .query((rs, n) -> map(rs, rs.getInt("location_count")))
                .list();
    }

    public Optional<TravelPlan> findById(UUID id) {
        return jdbc.sql("SELECT * FROM travel_plans WHERE id = :id")
                .param("id", id)
                .query((rs, n) -> map(rs, null))
                .optional();
    }

    public boolean lockForUpdate(UUID id) {
        return jdbc.sql("SELECT id FROM travel_plans WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query(UUID.class)
                .optional()
                .isPresent();
    }

    public TravelPlan insert(UUID id, CreatePlanRequest r) {
        return jdbc.sql("""
                        INSERT INTO travel_plans (id, title, description, start_date, end_date, budget, currency, is_public)
                        VALUES (:id, :title, :description, :startDate, :endDate, :budget, :currency, :isPublic)
                        RETURNING *
                        """)
                .param("id", id)
                .param("title", r.getTitle().trim())
                .param("description", r.getDescription())
                .param("startDate", r.getStartDate())
                .param("endDate", r.getEndDate())
                .param("budget", r.getBudget())
                .param("currency", r.getCurrency() == null ? "USD" : r.getCurrency())
                .param("isPublic", r.getIsPublic() != null && r.getIsPublic())
                .query((rs, n) -> map(rs, null))
                .single();
    }

    public Optional<TravelPlan> updateIfVersion(UUID id, int expectedVersion, Map<String, Object> columns) {
        String set = columns.keySet().stream()
                .map(c -> c + " = :" + c)
                .collect(Collectors.joining(", "));
        String sql = "UPDATE travel_plans SET " + (set.isEmpty() ? "" : set + ", ")
                + "version = version + 1 WHERE id = :id AND version = :expected RETURNING *";
        JdbcClient.StatementSpec spec = jdbc.sql(sql)
                .param("id", id)
                .param("expected", expectedVersion);
        for (Map.Entry<String, Object> e : columns.entrySet()) {
            spec = spec.param(e.getKey(), e.getValue());
        }
        return spec.query((rs, n) -> map(rs, null)).optional();
    }

    public Optional<Integer> findVersion(UUID id) {
        return jdbc.sql("SELECT version FROM travel_plans WHERE id = :id")
                .param("id", id)
                .query(Integer.class)
                .optional();
    }

    public boolean delete(UUID id) {
        return jdbc.sql("DELETE FROM travel_plans WHERE id = :id").param("id", id).update() > 0;
    }

    private static TravelPlan map(ResultSet rs, Integer locationCount) throws SQLException {
        return new TravelPlan(
                rs.getObject("id", UUID.class),
                rs.getString("title"),
                rs.getString("description"),
                rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class),
                rs.getBigDecimal("budget"),
                rs.getString("currency"),
                rs.getBoolean("is_public"),
                rs.getInt("version"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class),
                locationCount,
                null);
    }
}
