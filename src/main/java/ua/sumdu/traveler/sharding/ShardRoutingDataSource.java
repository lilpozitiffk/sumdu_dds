package ua.sumdu.traveler.sharding;

import java.util.Map;

import javax.sql.DataSource;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

import com.zaxxer.hikari.HikariDataSource;

public class ShardRoutingDataSource extends AbstractRoutingDataSource implements DisposableBean {

    private final Map<String, HikariDataSource> pools;

    public ShardRoutingDataSource(Map<String, HikariDataSource> pools) {
        this.pools = pools;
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

    public DataSource pool(String key) {
        return pools.get(key);
    }

    @Override
    public void destroy() {
        pools.values().forEach(HikariDataSource::close);
    }
}
