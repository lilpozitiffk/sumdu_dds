package ua.sumdu.traveler.projection;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import ua.sumdu.traveler.domain.TravelPlanAggregate;
import ua.sumdu.traveler.model.Location;
import ua.sumdu.traveler.model.TravelPlan;

@Component
public class PlanProjector {

    private final JdbcClient jdbc;

    public PlanProjector(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public int project(TravelPlanAggregate plan) {
        if (plan.deleted()) {
            return deletePlan(plan.id());
        }
        int rows = 0;
        if (plan.planChanged()) {
            rows += upsertPlan(plan.toPlan());
        }
        for (UUID id : plan.removedLocations()) {
            rows += deleteLocation(id);
        }
        for (UUID id : plan.changedLocations()) {
            rows += upsertLocation(plan.toLocation(id));
        }
        return rows;
    }

    public int rebuild(TravelPlanAggregate plan) {
        if (!plan.exists()) {
            return deletePlan(plan.id());
        }
        int rows = upsertPlan(plan.toPlan());
        Set<UUID> expected = new HashSet<>(plan.locationIds());
        for (UUID id : locationIdsOf(plan.id())) {
            if (!expected.contains(id)) {
                rows += deleteLocation(id);
            }
        }
        for (UUID id : plan.locationIds()) {
            rows += upsertLocation(plan.toLocation(id));
        }
        return rows;
    }

    public List<UUID> plansWithoutStream() {
        return jdbc.sql("""
                        SELECT p.id FROM travel_plans p
                        WHERE NOT EXISTS (SELECT 1 FROM event_streams s WHERE s.stream_id = p.id)
                        """)
                .query(UUID.class)
                .list();
    }

    public int deletePlan(UUID id) {
        return jdbc.sql("DELETE FROM travel_plans WHERE id = :id").param("id", id).update();
    }

    private int upsertPlan(TravelPlan p) {
        return jdbc.sql("""
                        INSERT INTO travel_plans (id, title, description, start_date, end_date, budget, currency,
                                                  is_public, version, created_at, updated_at)
                        VALUES (:id, :title, :description, :startDate, :endDate, :budget, :currency,
                                :isPublic, :version, :createdAt, :updatedAt)
                        ON CONFLICT (id) DO UPDATE SET
                            title = EXCLUDED.title, description = EXCLUDED.description,
                            start_date = EXCLUDED.start_date, end_date = EXCLUDED.end_date,
                            budget = EXCLUDED.budget, currency = EXCLUDED.currency, is_public = EXCLUDED.is_public,
                            version = EXCLUDED.version, created_at = EXCLUDED.created_at, updated_at = EXCLUDED.updated_at
                        WHERE ROW(travel_plans.*) IS DISTINCT FROM ROW(EXCLUDED.*)
                        """)
                .param("id", p.id())
                .param("title", p.title())
                .param("description", p.description())
                .param("startDate", p.startDate())
                .param("endDate", p.endDate())
                .param("budget", p.budget())
                .param("currency", p.currency())
                .param("isPublic", p.isPublic())
                .param("version", p.version())
                .param("createdAt", p.createdAt())
                .param("updatedAt", p.updatedAt())
                .update();
    }

    private int upsertLocation(Location l) {
        return jdbc.sql("""
                        INSERT INTO locations (id, travel_plan_id, name, address, latitude, longitude, visit_order,
                                               arrival_date, departure_date, budget, notes, version, created_at)
                        VALUES (:id, :planId, :name, :address, :latitude, :longitude, :visitOrder,
                                :arrivalDate, :departureDate, :budget, :notes, :version, :createdAt)
                        ON CONFLICT (id) DO UPDATE SET
                            travel_plan_id = EXCLUDED.travel_plan_id, name = EXCLUDED.name, address = EXCLUDED.address,
                            latitude = EXCLUDED.latitude, longitude = EXCLUDED.longitude,
                            visit_order = EXCLUDED.visit_order, arrival_date = EXCLUDED.arrival_date,
                            departure_date = EXCLUDED.departure_date, budget = EXCLUDED.budget, notes = EXCLUDED.notes,
                            version = EXCLUDED.version, created_at = EXCLUDED.created_at
                        WHERE ROW(locations.*) IS DISTINCT FROM ROW(EXCLUDED.*)
                        """)
                .param("id", l.id())
                .param("planId", l.travelPlanId())
                .param("name", l.name())
                .param("address", l.address())
                .param("latitude", l.latitude())
                .param("longitude", l.longitude())
                .param("visitOrder", l.visitOrder())
                .param("arrivalDate", l.arrivalDate())
                .param("departureDate", l.departureDate())
                .param("budget", l.budget())
                .param("notes", l.notes())
                .param("version", l.version())
                .param("createdAt", l.createdAt())
                .update();
    }

    private int deleteLocation(UUID id) {
        return jdbc.sql("DELETE FROM locations WHERE id = :id").param("id", id).update();
    }

    private List<UUID> locationIdsOf(UUID planId) {
        return jdbc.sql("SELECT id FROM locations WHERE travel_plan_id = :planId")
                .param("planId", planId)
                .query(UUID.class)
                .list();
    }
}
