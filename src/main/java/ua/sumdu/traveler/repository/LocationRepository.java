package ua.sumdu.traveler.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import ua.sumdu.traveler.model.Location;

@Repository
public class LocationRepository {

    private final JdbcClient jdbc;

    public LocationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Location> findByPlan(UUID planId) {
        return jdbc.sql("SELECT * FROM locations WHERE travel_plan_id = :planId ORDER BY visit_order")
                .param("planId", planId)
                .query((rs, n) -> map(rs))
                .list();
    }

    public Optional<Location> findById(UUID id) {
        return jdbc.sql("SELECT * FROM locations WHERE id = :id")
                .param("id", id)
                .query((rs, n) -> map(rs))
                .optional();
    }

    public Optional<UUID> findPlanId(UUID id) {
        return jdbc.sql("SELECT travel_plan_id FROM locations WHERE id = :id")
                .param("id", id)
                .query(UUID.class)
                .optional();
    }

    private static Location map(ResultSet rs) throws SQLException {
        return new Location(
                rs.getObject("id", UUID.class),
                rs.getObject("travel_plan_id", UUID.class),
                rs.getString("name"),
                rs.getString("address"),
                rs.getBigDecimal("latitude"),
                rs.getBigDecimal("longitude"),
                rs.getInt("visit_order"),
                rs.getObject("arrival_date", OffsetDateTime.class),
                rs.getObject("departure_date", OffsetDateTime.class),
                rs.getBigDecimal("budget"),
                rs.getString("notes"),
                rs.getInt("version"),
                rs.getObject("created_at", OffsetDateTime.class));
    }
}
