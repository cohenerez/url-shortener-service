package com.erez.shortener.cache;

import com.erez.shortener.config.ShortenerProperties;
import com.erez.shortener.model.RedirectTarget;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;


@Component
public class RedirectCache {

    private static final Logger log = LoggerFactory.getLogger(RedirectCache.class);
    // Use a new number when the format of the entries changes.
    private static final String PREFIX = "shortener:url:v2:";
    private static final String MISSING = "-";
    private static final String SUSPENDED = "!";
    private static final long NO_EXPIRY = -1;

    /**
     * Changes can reach Redis in the wrong order, so an entry is stored only if no newer one is cached.
     * A higher id is newer (the alias was deleted and created again), and then a higher version.
     */
    private static final RedisScript<Long> STORE = RedisScript.of("""
            local function age(entry)
                local id, version = string.match(entry, '^(%d+)|(%d+)|')
                return tonumber(id or -1), tonumber(version or -1)
            end
            local cachedId, cachedVersion = age(redis.call('GET', KEYS[1]) or '')
            local id, version = age(ARGV[1])
            if cachedId > id or (cachedId == id and cachedVersion > version) then
                return 0
            end
            redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ShortenerProperties.Cache settings;
    private volatile Boolean redisAvailable;

    public RedirectCache(StringRedisTemplate redis, ShortenerProperties properties) {
        this.redis = redis;
        this.settings = properties.cache();
    }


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

    public RedirectTarget get(String code, Function<String, RedirectTarget> loader) {
        if (!Boolean.TRUE.equals(redisAvailable)) {
            return loader.apply(code);
        }
        String cached;
        try {
            cached = redis.opsForValue().get(PREFIX + code);
        } catch (DataAccessException e) {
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

    /** Returns false if Redis did not accept the change, so that visitors may still get the old target. */
    public boolean put(String code, RedirectTarget target) {
        return storeChange(code, encode(target));
    }

    /** Leaves a marker, so that an older change that arrives late cannot bring the link back. */
    public void putDeleted(String code, RedirectTarget deleted) {
        storeChange(code, deleted.urlId() + "|" + (deleted.version() + 1) + "|" + MISSING);
    }

    private boolean storeChange(String code, String entry) {
        try {
            store(code, entry, settings.ttl());
            return true;
        } catch (DataAccessException e) {
            log.warn("Cache not updated, {} may be stale for up to {}: {}", code, settings.ttl(), e.getMessage());
            return false;
        }
    }

    private void fill(String code, RedirectTarget target) {
        try {
            if (target == RedirectTarget.MISSING) {
                store(code, MISSING, settings.negativeTtl());
            } else {
                store(code, encode(target), settings.ttl());
            }
        } catch (DataAccessException e) {
            log.debug("Cache not filled for {}", code, e);
        }
    }

    // The TTL does not depend on the link's expiration: an entry keeps older ones out only while it is cached.
    private void store(String code, String entry, Duration ttl) {
        redis.execute(STORE, List.of(PREFIX + code), entry, Long.toString(ttl.toMillis()));
    }

    // Formats: id|version|expiresAtMillis|longUrl, id|version|- if deleted, id|version|! if suspended,
    // or - for an unknown code
    private static String encode(RedirectTarget target) {
        if (target.suspended()) {
            return target.urlId() + "|" + target.version() + "|" + SUSPENDED;
        }
        long expiresAt = target.expiresAt() == null ? NO_EXPIRY : target.expiresAt().toEpochMilli();
        return target.urlId() + "|" + target.version() + "|" + expiresAt + "|" + target.longUrl();
    }

    private static RedirectTarget decode(String entry) {
        String[] parts = entry.split("\\|", 4);
        if (parts.length == 3 && parts[2].equals(SUSPENDED)) {
            return new RedirectTarget(Long.parseLong(parts[0]), Long.parseLong(parts[1]), "", null, true);
        }
        if (parts.length < 4) {
            return RedirectTarget.MISSING;
        }
        long expiresAt = Long.parseLong(parts[2]);
        return new RedirectTarget(Long.parseLong(parts[0]), Long.parseLong(parts[1]), parts[3],
                expiresAt == NO_EXPIRY ? null : Instant.ofEpochMilli(expiresAt), false);
    }
}
