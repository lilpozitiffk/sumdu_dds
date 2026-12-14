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

import ua.sumdu.traveler.sharding.ShardExecutor;
import ua.sumdu.traveler.storage.PhotoStorage;

@RestController
public class HealthController {

    private final JdbcClient jdbc;
    private final ShardExecutor shards;
    private final PhotoStorage storage;
    private final long startedAt = System.currentTimeMillis();

    public HealthController(JdbcClient jdbc, ShardExecutor shards, PhotoStorage storage) {
        this.jdbc = jdbc;
        this.shards = shards;
        this.storage = storage;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        long t0 = System.nanoTime();
        Map<String, Boolean> perShard = shards.onAllShards(key -> ping());
        boolean dbOk = perShard.values().stream().allMatch(Boolean::booleanValue);
        long dbMs = (System.nanoTime() - t0) / 1_000_000;

        Map<String, String> shardStatus = new LinkedHashMap<>();
        perShard.forEach((key, ok) -> shardStatus.put("db_" + key, ok ? "healthy" : "unhealthy"));

        Map<String, Object> database = new LinkedHashMap<>();
        database.put("status", dbOk ? "healthy" : "unhealthy");
        database.put("response_time", dbMs);
        database.put("shards", shardStatus);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", dbOk ? "healthy" : "unhealthy");
        body.put("timestamp", OffsetDateTime.now(ZoneOffset.UTC));
        body.put("uptime", System.currentTimeMillis() - startedAt);
        body.put("database", database);
        body.put("storage", Map.of("status", storage.isAvailable() ? "healthy" : "unhealthy"));
        return ResponseEntity.status(dbOk ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }

    private boolean ping() {
        try {
            return Integer.valueOf(1).equals(jdbc.sql("SELECT 1").query(Integer.class).single());
        } catch (RuntimeException e) {
            return false;
        }
    }
}
