package com.erez.shortener.service;

import com.erez.shortener.config.WriteServiceProperties;
import com.erez.shortener.repository.UrlWriteRepository;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;


@Service
public class CounterService {

    static final String KEY = "shortener:counter";
    private static final Logger log = LoggerFactory.getLogger(CounterService.class);

    private static final int RECOVERY_GAP_BLOCKS = 100;

    private static final RedisScript<Long> RESERVE = RedisScript.of("""
            if redis.call('EXISTS', KEYS[1]) == 0 then return -1 end
            return redis.call('INCRBY', KEYS[1], ARGV[1])
            """, Long.class);

    private static final RedisScript<Long> RAISE = RedisScript.of("""
            local current = tonumber(redis.call('GET', KEYS[1]) or '-1')
            if current < tonumber(ARGV[1]) then redis.call('SET', KEYS[1], ARGV[1]) end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final UrlWriteRepository urls;
    private final int blockSize;

    private final ReentrantLock lock = new ReentrantLock();
    private long next = 1;
    private long last = 0;
    private boolean counterIsBehind = false;

    public CounterService(StringRedisTemplate redis, UrlWriteRepository urls, WriteServiceProperties properties) {
        this.redis = redis;
        this.urls = urls;
        this.blockSize = properties.counter().blockSize();
    }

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
