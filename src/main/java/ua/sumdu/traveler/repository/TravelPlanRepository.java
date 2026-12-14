package ua.sumdu.traveler.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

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
