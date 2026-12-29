package ua.sumdu.traveler.sharding;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class ShardExecutor implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ShardExecutor.class);

    private final ShardDirectory directory;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;
    private final ExecutorService fanOut = Executors.newVirtualThreadPerTaskExecutor();

    public ShardExecutor(PlatformTransactionManager transactionManager, ShardDirectory directory) {
        this.directory = directory;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    public <T> T inShard(UUID id, Supplier<T> work) {
        return inShard(ShardMapping.keyOf(id), work);
    }

    public <T> T inTransaction(UUID id, Supplier<T> work) {
        return inShard(ShardMapping.keyOf(id), () -> writeTx.execute(status -> work.get()));
    }

    public <T> T inReadOnlyTransaction(UUID id, Supplier<T> work) {
        return inShard(ShardMapping.keyOf(id), () -> readTx.execute(status -> work.get()));
    }

    public <T> T inTransactionOnKey(String key, Supplier<T> work) {
        return inShard(key, () -> writeTx.execute(status -> work.get()));
    }

    public <T> Map<String, T> onAllShards(Function<String, T> work) {
        Map<String, Future<T>> futures = new LinkedHashMap<>();
        for (char c : ShardMapping.KEYS.toCharArray()) {
            String key = String.valueOf(c);
            futures.put(key, fanOut.submit(() -> inShard(key, () -> work.apply(key))));
        }
        Map<String, T> results = new LinkedHashMap<>();
        for (Map.Entry<String, Future<T>> e : futures.entrySet()) {
            results.put(e.getKey(), await(e.getValue()));
        }
        return results;
    }

    private <T> T inShard(String key, Supplier<T> work) {
        try {
            return runIn(key, work);
        } catch (RuntimeException e) {
            if (!ShardMoved.isSignal(e)) {
                throw e;
            }
            log.info("db_{} is not available on its server ({}), reloading shard mapping", key, e.getMessage());
            try {
                directory.refresh();
            } catch (RuntimeException refreshError) {
                e.addSuppressed(refreshError);
                throw e;
            }
            return runIn(key, work);
        }
    }

    private static <T> T runIn(String key, Supplier<T> work) {
        String previous = ShardContext.set(key);
        try {
            return work.get();
        } finally {
            ShardContext.restore(previous);
        }
    }

    private static <T> T await(Future<T> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while querying shards", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException(e.getCause());
        }
    }

    @Override
    public void destroy() {
        fanOut.shutdownNow();
    }
}
