package ua.sumdu.traveler.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import ua.sumdu.traveler.api.dto.CreateLocationRequest;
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

    public Optional<UUID> findPlanId(UUID id) {
        return jdbc.sql("SELECT travel_plan_id FROM locations WHERE id = :id")
                .param("id", id)
                .query(UUID.class)
                .optional();
    }

    public Optional<Location> findForUpdate(UUID id) {
        return jdbc.sql("SELECT * FROM locations WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query((rs, n) -> map(rs))
                .optional();
    }

    public Location insertNext(UUID id, UUID planId, CreateLocationRequest r) {
        return jdbc.sql("""
                        INSERT INTO locations (id, travel_plan_id, name, address, latitude, longitude, visit_order,
                                               arrival_date, departure_date, budget, notes)
                        VALUES (:id, :planId, :name, :address, :latitude, :longitude,
                                (SELECT COALESCE(MAX(visit_order), 0) + 1 FROM locations WHERE travel_plan_id = :planId),
                                :arrivalDate, :departureDate, :budget, :notes)
                        RETURNING *
                        """)
                .param("id", id)
                .param("planId", planId)
                .param("name", r.getName().trim())
                .param("address", r.getAddress())
                .param("latitude", r.getLatitude())
                .param("longitude", r.getLongitude())
                .param("arrivalDate", r.getArrivalDate())
                .param("departureDate", r.getDepartureDate())
                .param("budget", r.getBudget())
                .param("notes", r.getNotes())
                .query((rs, n) -> map(rs))
                .single();
    }

    public int maxOrder(UUID planId) {
        return jdbc.sql("SELECT COALESCE(MAX(visit_order), 0) FROM locations WHERE travel_plan_id = :planId")
                .param("planId", planId)
                .query(Integer.class)
                .single();
    }

    public void shiftOrders(UUID planId, UUID exceptId, int from, int to, int delta) {
        jdbc.sql("""
                        UPDATE locations SET visit_order = visit_order + :delta, version = version + 1
                        WHERE travel_plan_id = :planId AND id <> :exceptId AND visit_order BETWEEN :from AND :to
                        """)
                .param("delta", delta)
                .param("planId", planId)
                .param("exceptId", exceptId)
                .param("from", from)
                .param("to", to)
                .update();
    }

    public Location update(UUID id, Map<String, Object> columns) {
        String set = columns.keySet().stream()
                .map(c -> c + " = :" + c)
                .collect(Collectors.joining(", "));
        JdbcClient.StatementSpec spec = jdbc.sql("UPDATE locations SET " + set + ", version = version + 1 WHERE id = :id RETURNING *")
                .param("id", id);
        for (Map.Entry<String, Object> e : columns.entrySet()) {
            spec = spec.param(e.getKey(), e.getValue());
        }
        return spec.query((rs, n) -> map(rs)).single();
    }

    public boolean delete(UUID id) {
        return jdbc.sql("DELETE FROM locations WHERE id = :id").param("id", id).update() > 0;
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
