package ua.sumdu.traveler.sharding;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import io.micrometer.core.instrument.MeterRegistry;

public class ShardRoutingDataSource extends AbstractRoutingDataSource implements DisposableBean {

    private final Map<String, HikariDataSource> pools = new ConcurrentHashMap<>();
    private final Map<String, String> sources = new ConcurrentHashMap<>();
    private final String username;
    private final String password;
    private final int poolSize;
    private final long timeout;
    private final String isolation;
    private final MeterRegistry meters;
    private final ShardPoolers poolers;
    private final ScheduledExecutorService closer = Executors.newSingleThreadScheduledExecutor();

    public ShardRoutingDataSource(ShardMapping mapping, String username, String password, int poolSize, long timeout,
                                  String isolation, MeterRegistry meters, ShardPoolers poolers) {
        this.username = username;
        this.password = password;
        this.poolSize = poolSize;
        this.timeout = timeout;
        this.isolation = isolation;
        this.meters = meters;
        this.poolers = poolers;
        mapping.urls().forEach((key, url) -> pools.put(key, create(key, url)));
        setTargetDataSources(Map.copyOf(pools));
        setLenientFallback(false);
        afterPropertiesSet();
    }

    @Override
    protected Object determineCurrentLookupKey() {
        String key = ShardContext.current();
        if (key == null) {
            throw new IllegalStateException("No shard selected for the current operation");
        }
        return key;
    }

    @Override
    protected DataSource determineTargetDataSource() {
        Object key = determineCurrentLookupKey();
        DataSource pool = pools.get(key);
        if (pool == null) {
            throw new IllegalStateException("Unknown shard " + key);
        }
        return pool;
    }

    public synchronized Map<String, String> apply(ShardMapping mapping) {
        Map<String, String> changed = new LinkedHashMap<>();
        mapping.urls().forEach((key, url) -> {
            HikariDataSource current = pools.get(key);
            if (current != null && current.getJdbcUrl().equals(poolers.route(url))) {
                return;
            }
            pools.put(key, create(key, url));
            changed.put(key, url);
            if (current != null) {
                current.getHikariPoolMXBean().softEvictConnections();
                closer.schedule(current::close, 10, TimeUnit.SECONDS);
            }
        });
        return changed;
    }

    public String url(String key) {
        return sources.get(key);
    }

    public String connectUrl(String key) {
        HikariDataSource pool = pools.get(key);
        return pool == null ? null : pool.getJdbcUrl();
    }

    private HikariDataSource create(String key, String url) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("shard-" + key + "-" + ShardMapping.host(url));
        config.setJdbcUrl(poolers.route(url));
        sources.put(key, url);
        config.setUsername(username);
        config.setPassword(password);
        config.setMaximumPoolSize(poolSize);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(timeout);
        config.setInitializationFailTimeout(-1);
        config.setTransactionIsolation(isolation);
        config.setMetricRegistry(meters);
        return new HikariDataSource(config);
    }

    @Override
    public void destroy() {
        closer.shutdownNow();
        pools.values().forEach(HikariDataSource::close);
    }
}
