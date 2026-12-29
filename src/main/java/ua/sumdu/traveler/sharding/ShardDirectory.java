package ua.sumdu.traveler.sharding;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;

public class ShardDirectory implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ShardDirectory.class);

    private final ShardRegistry registry;
    private final ShardRoutingDataSource routing;
    private final ScheduledExecutorService refresher = Executors.newSingleThreadScheduledExecutor();
    private volatile OffsetDateTime loadedAt = OffsetDateTime.now(ZoneOffset.UTC);
    private volatile long reloads;

    public ShardDirectory(ShardRegistry registry, ShardRoutingDataSource routing, long refreshMs) {
        this.registry = registry;
        this.routing = routing;
        if (refreshMs > 0 && registry.usesRegistry()) {
            refresher.scheduleWithFixedDelay(this::refreshQuietly, refreshMs, refreshMs, TimeUnit.MILLISECONDS);
        }
    }

    public synchronized Map<String, String> refresh() {
        ShardMapping mapping = registry.read();
        Map<String, String> changed = routing.apply(mapping);
        loadedAt = OffsetDateTime.now(ZoneOffset.UTC);
        reloads++;
        if (!changed.isEmpty()) {
            log.info("Shard mapping changed from {}: {}", registry.lastSource(), changed);
        }
        return changed;
    }

    public Map<String, Object> describe() {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("source", registry.lastSource());
        d.put("loaded_at", loadedAt);
        d.put("reloads", reloads);
        Map<String, String> servers = new LinkedHashMap<>();
        Map<String, String> via = new LinkedHashMap<>();
        for (char c : ShardMapping.KEYS.toCharArray()) {
            String key = String.valueOf(c);
            String url = routing.url(key);
            String connect = routing.connectUrl(key);
            servers.put("db_" + key, url == null ? null : ShardMapping.host(url));
            via.put("db_" + key, connect == null ? null : ShardMapping.host(connect) + ":" + ShardMapping.port(connect));
        }
        d.put("servers", servers);
        d.put("connections", via);
        return d;
    }

    private void refreshQuietly() {
        try {
            refresh();
        } catch (RuntimeException e) {
            log.warn("Shard registry refresh failed: {}", e.getMessage());
        }
    }

    @Override
    public void destroy() {
        refresher.shutdownNow();
    }
}
