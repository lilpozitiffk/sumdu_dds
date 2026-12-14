package ua.sumdu.traveler.sharding;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

@Configuration
public class ShardConfig {

    @Bean
    public ShardMapping shardMapping(@Value("${shard.mapping}") String file) {
        return ShardMapping.load(Path.of(file));
    }

    @Bean
    public ShardRoutingDataSource dataSource(ShardMapping mapping,
                                             @Value("${shard.username}") String username,
                                             @Value("${shard.password}") String password,
                                             @Value("${shard.pool-size-per-shard}") int poolSize,
                                             @Value("${shard.connection-timeout-ms}") long timeout) {
        Map<String, HikariDataSource> pools = new LinkedHashMap<>();
        mapping.urls().forEach((key, url) -> {
            HikariConfig config = new HikariConfig();
            config.setPoolName("shard-" + key);
            config.setJdbcUrl(url);
            config.setUsername(username);
            config.setPassword(password);
            config.setMaximumPoolSize(poolSize);
            config.setMinimumIdle(1);
            config.setConnectionTimeout(timeout);
            pools.put(key, new HikariDataSource(config));
        });
        return new ShardRoutingDataSource(pools);
    }
}
