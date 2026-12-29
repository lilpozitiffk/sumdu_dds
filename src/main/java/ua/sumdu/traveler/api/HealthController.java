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
import ua.sumdu.traveler.sharding.ShardDirectory;
import ua.sumdu.traveler.sharding.ShardExecutor;
import ua.sumdu.traveler.storage.PhotoStorage;

@RestController
public class HealthController {

    private final JdbcClient jdbc;
    private final ShardExecutor shards;
    private final ShardDirectory directory;
    private final PlanCache cache;
    private final PhotoStorage storage;
    private final long startedAt = System.currentTimeMillis();

    public HealthController(JdbcClient jdbc, ShardExecutor shards, ShardDirectory directory, PlanCache cache,
                            PhotoStorage storage) {
        this.jdbc = jdbc;
        this.shards = shards;
        this.directory = directory;
        this.cache = cache;
        this.storage = storage;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        long t0 = System.nanoTime();
        Map<String, String> isolationByShard = shards.onAllShards(key -> isolation());
        boolean dbOk = isolationByShard.values().stream().allMatch(v -> !v.isEmpty());
        String isolation = isolationByShard.values().stream().filter(v -> !v.isEmpty()).distinct()
                .reduce((a, b) -> a + ", " + b).orElse(null);
        long dbMs = (System.nanoTime() - t0) / 1_000_000;

        Map<String, String> shardStatus = new LinkedHashMap<>();
        isolationByShard.forEach((key, value) -> shardStatus.put("db_" + key, value.isEmpty() ? "unhealthy" : "healthy"));

        Map<String, Object> database = new LinkedHashMap<>();
        database.put("status", dbOk ? "healthy" : "unhealthy");
        database.put("response_time", dbMs);
        database.put("isolation", isolation);
        database.put("shards", shardStatus);
        database.put("mapping", directory.describe());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", dbOk ? "healthy" : "unhealthy");
        body.put("timestamp", OffsetDateTime.now(ZoneOffset.UTC));
        body.put("uptime", System.currentTimeMillis() - startedAt);
        body.put("database", database);
        body.put("plan_cache", cache.stats());
        body.put("storage", Map.of("status", storage.isAvailable() ? "healthy" : "unhealthy"));
        return ResponseEntity.status(dbOk ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }

    private String isolation() {
        try {
            String value = jdbc.sql("SHOW transaction_isolation").query(String.class).single();
            return value == null ? "" : value;
        } catch (RuntimeException e) {
            return "";
        }
    }
}
