package com.erez.shortener.gateway.ratelimit;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.support.HasRouteId;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponseException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * The RateLimit filter of the routes in application.yml. Each client has its own allowance per route,
 * which refills steadily. The counts are in Redis, so all gateway instances share them.
 *
 * <p>If Redis is down or slow, requests are let through: links must keep working.
 */
@Component
class RateLimitGatewayFilterFactory extends AbstractGatewayFilterFactory<RateLimitGatewayFilterFactory.Config> {

    static final Duration REDIS_TIMEOUT = Duration.ofMillis(50);
    private static final int SECONDS_PER_MINUTE = 60;

    private final RedisRateLimiter limiter;
    private final ClientAddress clientAddress;
    private final MeterRegistry meters;

    RateLimitGatewayFilterFactory(RedisRateLimiter limiter, ClientAddress clientAddress, MeterRegistry meters) {
        super(Config.class);
        this.limiter = limiter;
        this.clientAddress = clientAddress;
        this.meters = meters;
    }

    @Override
    public List<String> shortcutFieldOrder() {
        return List.of("perMinute");
    }

    @Override
    public GatewayFilter apply(Config config) {
        int perMinute = config.getPerMinute();
        if (perMinute < 1) {
            throw new IllegalArgumentException("RateLimit must be at least 1, but is " + perMinute);
        }
        String route = config.getRouteId();
        // The limiter adds whole tokens per second. A request costs 60, so the rate is per minute.
        limiter.getConfig().put(route, new RedisRateLimiter.Config()
                .setReplenishRate(perMinute)
                .setRequestedTokens(SECONDS_PER_MINUTE)
                .setBurstCapacity(Math.multiplyExact(perMinute, SECONDS_PER_MINUTE)));
        int secondsPerRequest = Math.ceilDiv(SECONDS_PER_MINUTE, perMinute);

        return (exchange, chain) -> isAllowed(route, clientAddress.of(exchange)).flatMap(allowed -> {
            if (allowed) {
                return chain.filter(exchange);
            }
            meters.counter("shortener.requests.limited", "route", route).increment();
            return Mono.error(tooManyRequests(secondsPerRequest));
        });
    }

    private Mono<Boolean> isAllowed(String route, String client) {
        // On another thread, because opening the Redis connection blocks.
        return Mono.defer(() -> limiter.isAllowed(route, client))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(REDIS_TIMEOUT)
                .onErrorReturn(new RateLimiter.Response(true, Map.of()))
                .map(RateLimiter.Response::isAllowed);
    }

    private static ErrorResponseException tooManyRequests(int retryAfterSeconds) {
        HttpStatus status = HttpStatus.TOO_MANY_REQUESTS;
        ErrorResponseException error = new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(
                status, "Too many requests. Please wait a moment and try again."), null);
        error.getHeaders().set(HttpHeaders.RETRY_AFTER, Integer.toString(retryAfterSeconds));
        return error;
    }

    static class Config implements HasRouteId {

        private int perMinute;
        private String routeId;

        public int getPerMinute() {
            return perMinute;
        }

        public void setPerMinute(int perMinute) {
            this.perMinute = perMinute;
        }

        @Override
        public String getRouteId() {
            return routeId;
        }

        @Override
        public void setRouteId(String routeId) {
            this.routeId = routeId;
        }
    }
}
