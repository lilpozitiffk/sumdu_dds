package ua.sumdu.traveler.cache;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

import ua.sumdu.traveler.model.TravelPlan;

@Component
public class PlanCache {

    private static final int STRIPES = 1024;

    private final int capacity;
    private final LinkedHashMap<UUID, TravelPlan> entries;
    private final long[] stamps = new long[STRIPES];
    private long hits;
    private long misses;
    private long evictions;
    private long invalidations;

    public PlanCache(@Value("${plan-cache.size:100}") int capacity, MeterRegistry meters) {
        this.capacity = Math.max(0, capacity);
        this.entries = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<UUID, TravelPlan> eldest) {
                if (size() > PlanCache.this.capacity) {
                    evictions++;
                    return true;
                }
                return false;
            }
        };
        Gauge.builder("traveler.plan.cache.size", this, PlanCache::size).register(meters);
        FunctionCounter.builder("traveler.plan.cache.requests", this, c -> c.read(true)).tag("result", "hit").register(meters);
        FunctionCounter.builder("traveler.plan.cache.requests", this, c -> c.read(false)).tag("result", "miss").register(meters);
        FunctionCounter.builder("traveler.plan.cache.evictions", this, PlanCache::evictionCount).register(meters);
    }

    public boolean enabled() {
        return capacity > 0;
    }

    public TravelPlan get(UUID id, Supplier<TravelPlan> loader) {
        if (!enabled()) {
            return loader.get();
        }
        int stripe = stripe(id);
        long stamp;
        synchronized (this) {
            TravelPlan cached = entries.get(id);
            if (cached != null) {
                hits++;
                return cached;
            }
            misses++;
            stamp = stamps[stripe];
        }
        TravelPlan loaded = loader.get();
        synchronized (this) {
            if (stamps[stripe] == stamp) {
                entries.put(id, loaded);
            }
        }
        return loaded;
    }

    public void invalidate(UUID id) {
        if (!enabled() || id == null) {
            return;
        }
        evict(id);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    evict(id);
                }
            });
        }
    }

    public synchronized Map<String, Object> stats() {
        Map<String, Object> s = new LinkedHashMap<>();
        long total = hits + misses;
        s.put("capacity", capacity);
        s.put("size", entries.size());
        s.put("hits", hits);
        s.put("misses", misses);
        s.put("hit_ratio", total == 0 ? 0.0 : Math.round(hits * 1000.0 / total) / 1000.0);
        s.put("evictions", evictions);
        s.put("invalidations", invalidations);
        return s;
    }

    private synchronized void evict(UUID id) {
        stamps[stripe(id)]++;
        if (entries.remove(id) != null) {
            invalidations++;
        }
    }

    private synchronized int size() {
        return entries.size();
    }

    private synchronized long read(boolean hit) {
        return hit ? hits : misses;
    }

    private synchronized long evictionCount() {
        return evictions;
    }

    private static int stripe(UUID id) {
        return (id.hashCode() & 0x7fffffff) % STRIPES;
    }
}
