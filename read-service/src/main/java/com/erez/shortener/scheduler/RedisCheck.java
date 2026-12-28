package com.erez.shortener.scheduler;

import com.erez.shortener.cache.RedirectCache;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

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
