package com.erez.shortener.url;

import com.erez.shortener.config.WriteServiceProperties;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

/**
 * Hands out globally unique numbers from an atomic Redis counter.
 *
 * <p>Each instance reserves a block of values at a time, so most calls never touch Redis. Unused
 * values are skipped on restart, which is harmless.
 */
@Service
public class CounterService {

    static final String KEY = "shortener:counter";
    private static final Logger log = LoggerFactory.getLogger(CounterService.class);

    /** Values to skip past the database maximum on recovery, covering blocks other instances still hold. */
    private static final int RECOVERY_GAP_BLOCKS = 100;

    /** Reserves a block, or returns -1 if the counter is missing (never silently restarts at zero). */
    private static final RedisScript<Long> RESERVE = RedisScript.of("""
            if redis.call('EXISTS', KEYS[1]) == 0 then return -1 end
            return redis.call('INCRBY', KEYS[1], ARGV[1])
            """, Long.class);

    /** Moves the counter up to the given value; never moves it down. */
    private static final RedisScript<Long> RAISE = RedisScript.of("""
            local current = tonumber(redis.call('GET', KEYS[1]) or '-1')
            if current < tonumber(ARGV[1]) then redis.call('SET', KEYS[1], ARGV[1]) end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final UrlWriteRepository urls;
    private final int blockSize;

    // A ReentrantLock rather than synchronized: blocking inside synchronized pins virtual threads on Java 21.
    private final ReentrantLock lock = new ReentrantLock();
    private long next = 1;
    private long last = 0;
    private boolean counterIsBehind = false;

    public CounterService(StringRedisTemplate redis, UrlWriteRepository urls, WriteServiceProperties properties) {
        this.redis = redis;
        this.urls = urls;
        this.blockSize = properties.counter().blockSize();
    }

    /** Safe to retry after a Redis failure: at worst, one reserved block goes unused. */
    public long next() {
        lock.lock();
        try {
            if (next > last) {
                reserveBlock();
            }
            return next++;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Reports that a value was used before, meaning Redis lost recent increments (for example in a
     * failover to a lagging replica). The next call moves the counter past everything in the database.
     */
    public void reportReusedValue() {
        lock.lock();
        try {
            last = next - 1;
            counterIsBehind = true;
        } finally {
            lock.unlock();
        }
    }

    private void reserveBlock() {
        if (counterIsBehind) {
            raiseAboveDatabase();
            counterIsBehind = false;
        }
        long end = reserve();
        if (end < 0) {
            raiseAboveDatabase();
            end = reserve();
        }
        if (end < 0) {
            throw new IllegalStateException("Redis counter disappeared while it was being restored");
        }
        last = end;
        next = end - blockSize + 1;
    }

    private long reserve() {
        return redis.execute(RESERVE, List.of(KEY), Integer.toString(blockSize));
    }

    private void raiseAboveDatabase() {
        long floor = urls.maxCounterValue() + (long) RECOVERY_GAP_BLOCKS * blockSize;
        log.warn("Raising the Redis counter to at least {}", floor);
        redis.execute(RAISE, List.of(KEY), Long.toString(floor));
    }
}
