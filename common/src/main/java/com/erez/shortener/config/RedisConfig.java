package com.erez.shortener.config;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.TimeoutOptions;
import io.netty.util.HashedWheelTimer;
import io.netty.util.concurrent.DefaultThreadFactory;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.data.redis.ClientResourcesBuilderCustomizer;
import org.springframework.boot.autoconfigure.data.redis.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Makes Redis problems show up quickly, so that callers can fall back in time. */
@Configuration
public class RedisConfig {

    @Bean
    LettuceClientOptionsBuilderCustomizer redisFailsFast(ShortenerProperties properties) {
        return options -> options
                // While disconnected, fail commands at once instead of queueing them until the timeout.
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .timeoutOptions(TimeoutOptions.enabled(properties.redisCommandTimeout()));
    }

    /**
     * Lettuce notices timeouts only when its timer ticks. The default tick of 100 ms would stretch a
     * 50 ms timeout to as much as 150 ms.
     */
    @Bean(destroyMethod = "stop")
    HashedWheelTimer redisTimer() {
        return new HashedWheelTimer(new DefaultThreadFactory("redis-timer", true), 10, TimeUnit.MILLISECONDS);
    }

    @Bean
    ClientResourcesBuilderCustomizer preciseRedisTimeouts(HashedWheelTimer redisTimer) {
        return resources -> resources.timer(redisTimer);
    }
}
