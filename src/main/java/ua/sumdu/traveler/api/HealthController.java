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

@RestController
public class HealthController {

    private final JdbcClient jdbc;
    private final long startedAt = System.currentTimeMillis();

    public HealthController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        long t0 = System.nanoTime();
        boolean dbOk;
        try {
            dbOk = Integer.valueOf(1).equals(jdbc.sql("SELECT 1").query(Integer.class).single());
        } catch (RuntimeException e) {
            dbOk = false;
        }
        long dbMs = (System.nanoTime() - t0) / 1_000_000;

        Map<String, Object> database = new LinkedHashMap<>();
        database.put("status", dbOk ? "healthy" : "unhealthy");
        database.put("response_time", dbMs);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", dbOk ? "healthy" : "unhealthy");
        body.put("timestamp", OffsetDateTime.now(ZoneOffset.UTC));
        body.put("uptime", System.currentTimeMillis() - startedAt);
        body.put("database", database);
        return ResponseEntity.status(dbOk ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }
}
