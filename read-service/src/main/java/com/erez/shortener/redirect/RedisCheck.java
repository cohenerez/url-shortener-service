package com.erez.shortener.redirect;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Keeps {@link RedirectCache} informed about whether Redis is reachable. */
@Component
class RedisCheck {

    private final RedirectCache cache;

    RedisCheck(RedirectCache cache) {
        this.cache = cache;
    }

    @Scheduled(fixedRateString = "${shortener.cache.health-check-interval}")
    void run() {
        cache.checkRedis();
    }
}
