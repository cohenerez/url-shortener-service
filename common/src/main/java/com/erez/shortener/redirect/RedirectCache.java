package com.erez.shortener.redirect;

import com.erez.shortener.config.ShortenerProperties;
import com.erez.shortener.url.ShortUrl;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis cache of short code to redirect target, shared by the services: read-service reads and fills
 * it, and write-service updates it whenever a URL changes. Redis failures never reach the caller, so
 * redirects keep working from the database while Redis is down.
 *
 * <p>Writers overwrite entries, whereas readers only fill empty ones. A slow reader therefore cannot
 * replace a fresh entry with the old row it loaded before the change. Deletes leave a "missing"
 * marker for the same reason.
 */
@Component
public class RedirectCache {

    private static final Logger log = LoggerFactory.getLogger(RedirectCache.class);
    private static final String PREFIX = "shortener:url:";
    private static final String MISSING = "-";
    private static final long NO_EXPIRY = -1;

    private final StringRedisTemplate redis;
    private final ShortenerProperties.Cache settings;
    private final Clock clock;
    /** Null until the first check completes. */
    private volatile Boolean redisAvailable;

    public RedirectCache(StringRedisTemplate redis, ShortenerProperties properties, Clock clock) {
        this.redis = redis;
        this.settings = properties.cache();
        this.clock = clock;
    }

    /**
     * Must be called regularly by a service that reads: {@link #get} uses Redis only while this check
     * succeeds. Otherwise every visitor would wait for a timeout, or queue for a connection, for as
     * long as Redis is unreachable.
     */
    public void checkRedis() {
        boolean available;
        try {
            redis.execute((RedisCallback<String>) RedisConnection::ping);
            available = true;
        } catch (DataAccessException e) {
            available = false;
        }
        if (!Objects.equals(redisAvailable, available)) {
            redisAvailable = available;
            if (available) {
                log.info("Redis is available, serving redirects from the cache");
            } else {
                log.warn("Redis is unavailable, serving redirects from the database");
            }
        }
    }

    /** Returns the cached target, or loads and caches it. */
    public RedirectTarget get(String code, Function<String, RedirectTarget> loader) {
        if (!Boolean.TRUE.equals(redisAvailable)) {
            return loader.apply(code);
        }
        String cached;
        try {
            cached = redis.opsForValue().get(PREFIX + code);
        } catch (DataAccessException e) {
            // Not cached afterwards: if Redis is stalling, that would cost the visitor a second timeout.
            log.debug("Cache read failed for {}", code, e);
            return loader.apply(code);
        }
        if (cached != null) {
            return decode(cached);
        }
        RedirectTarget loaded = loader.apply(code);
        fill(code, loaded);
        return loaded;
    }

    public void put(ShortUrl url) {
        overwrite(url.code(), encode(RedirectTarget.of(url)), ttlFor(url.expiresAt()));
    }

    public void putMissing(String code) {
        overwrite(code, MISSING, settings.negativeTtl());
    }

    private void overwrite(String code, String value, Duration ttl) {
        try {
            redis.opsForValue().set(PREFIX + code, value, ttl);
        } catch (DataAccessException e) {
            log.warn("Cache not updated, {} may be stale for up to {}: {}", code, settings.ttl(), e.getMessage());
        }
    }

    private void fill(String code, RedirectTarget target) {
        try {
            if (target == RedirectTarget.MISSING) {
                redis.opsForValue().setIfAbsent(PREFIX + code, MISSING, settings.negativeTtl());
            } else {
                redis.opsForValue().setIfAbsent(PREFIX + code, encode(target), ttlFor(target.expiresAt()));
            }
        } catch (DataAccessException e) {
            log.debug("Cache not filled for {}", code, e);
        }
    }

    /** Never outlives the URL. Already expired URLs are cached briefly, to answer 410 cheaply. */
    private Duration ttlFor(Instant expiresAt) {
        if (expiresAt == null) {
            return settings.ttl();
        }
        Duration left = Duration.between(clock.instant(), expiresAt);
        if (left.toMillis() <= 0) {
            return settings.negativeTtl();
        }
        return left.compareTo(settings.ttl()) < 0 ? left : settings.ttl();
    }

    // Format: id|expiresAtMillis|longUrl
    private static String encode(RedirectTarget target) {
        long expiresAt = target.expiresAt() == null ? NO_EXPIRY : target.expiresAt().toEpochMilli();
        return target.urlId() + "|" + expiresAt + "|" + target.longUrl();
    }

    private static RedirectTarget decode(String value) {
        if (value.equals(MISSING)) {
            return RedirectTarget.MISSING;
        }
        String[] parts = value.split("\\|", 3);
        long expiresAt = Long.parseLong(parts[1]);
        return new RedirectTarget(
                Long.parseLong(parts[0]), parts[2], expiresAt == NO_EXPIRY ? null : Instant.ofEpochMilli(expiresAt));
    }
}
