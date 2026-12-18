package ua.sumdu.traveler.api;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import ua.sumdu.traveler.cache.PlanCache;

@RestController
public class HealthController {

    private final JdbcClient jdbc;
    private final PlanCache cache;
    private final long startedAt = System.currentTimeMillis();

    public HealthController(JdbcClient jdbc, PlanCache cache) {
        this.jdbc = jdbc;
        this.cache = cache;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        long t0 = System.nanoTime();
        boolean dbOk;
        String isolation = null;
        try {
            isolation = jdbc.sql("SHOW transaction_isolation").query(String.class).single();
            dbOk = isolation != null;
        } catch (RuntimeException e) {
            dbOk = false;
        }
        long dbMs = (System.nanoTime() - t0) / 1_000_000;

        Map<String, Object> database = new LinkedHashMap<>();
        database.put("status", dbOk ? "healthy" : "unhealthy");
        database.put("response_time", dbMs);
        database.put("isolation", isolation);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", dbOk ? "healthy" : "unhealthy");
        body.put("timestamp", OffsetDateTime.now(ZoneOffset.UTC));
        body.put("uptime", System.currentTimeMillis() - startedAt);
        body.put("database", database);
        body.put("plan_cache", cache.stats());
        return ResponseEntity.status(dbOk ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }
}
