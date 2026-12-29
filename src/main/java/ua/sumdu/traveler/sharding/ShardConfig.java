package ua.sumdu.traveler.sharding;

import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.micrometer.core.instrument.MeterRegistry;

@Configuration
public class ShardConfig {

    @Bean
    public ShardRegistry shardRegistry(@Value("${shard.registry.urls}") String registryUrls,
                                       @Value("${shard.mapping}") String file,
                                       @Value("${shard.username}") String username,
                                       @Value("${shard.password}") String password) {
        return new ShardRegistry(registryUrls, Path.of(file), username, password);
    }

    @Bean
    public ShardRoutingDataSource dataSource(ShardRegistry registry,
                                             @Value("${shard.username}") String username,
                                             @Value("${shard.password}") String password,
                                             @Value("${shard.pool-size-per-shard}") int poolSize,
                                             @Value("${shard.connection-timeout-ms}") long timeout,
                                             @Value("${shard.isolation}") String isolation,
                                             @Value("${shard.poolers}") String poolers,
                                             MeterRegistry meters) {
        return new ShardRoutingDataSource(registry.read(), username, password, poolSize, timeout, isolation, meters,
                ShardPoolers.parse(poolers));
    }

    @Bean
    public ShardDirectory shardDirectory(ShardRegistry registry, ShardRoutingDataSource routing,
                                         @Value("${shard.registry.refresh-ms}") long refreshMs) {
        return new ShardDirectory(registry, routing, refreshMs);
    }
}
