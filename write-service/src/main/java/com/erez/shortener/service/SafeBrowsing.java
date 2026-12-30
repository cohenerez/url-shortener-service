package com.erez.shortener.service;

import com.erez.shortener.config.WriteServiceProperties;
import com.erez.shortener.security.SecretTokens;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** Asks Google whether a website is known to be dangerous. Switched off without an API key. */
@Service
public class SafeBrowsing {

    public enum Verdict { ALLOWED, DANGEROUS, NO_ANSWER }

    record Answer(List<Object> threats, String cacheDuration) {

        boolean isDangerous() {
            return threats != null && !threats.isEmpty();
        }
    }

    private static final Logger log = LoggerFactory.getLogger(SafeBrowsing.class);
    private static final String PREFIX = "shortener:safe-browsing:";
    private static final String DANGEROUS = "dangerous";
    private static final String SAFE = "safe";

    private final RestClient google;
    private final CircuitBreaker circuitBreaker;
    private final StringRedisTemplate redis;
    private final boolean enabled;

    public SafeBrowsing(RestClient.Builder builder, CircuitBreakerFactory<?, ?> circuitBreakers,
                        StringRedisTemplate redis, WriteServiceProperties properties) {
        String apiKey = properties.safeBrowsing().apiKey();
        this.google = builder
                .baseUrl(properties.safeBrowsing().url())
                .defaultHeader("X-Goog-Api-Key", apiKey)
                .build();
        this.circuitBreaker = circuitBreakers.create("google");
        this.redis = redis;
        this.enabled = !apiKey.isBlank();
        log.info("Checking websites with Google Safe Browsing: {}", enabled ? "on" : "off, there is no API key");
    }

    public Verdict check(String url) {
        if (!enabled) {
            return Verdict.ALLOWED;
        }
        String key = PREFIX + SecretTokens.hash(url);
        String known = recall(key);
        if (known != null) {
            return known.equals(DANGEROUS) ? Verdict.DANGEROUS : Verdict.ALLOWED;
        }
        Answer answer = circuitBreaker.run(() -> ask(url), e -> {
            log.warn("A website was not checked, because Google Safe Browsing failed: {}", e.getMessage());
            return null;
        });
        if (answer == null) {
            return Verdict.NO_ANSWER;
        }
        remember(key, answer);
        return answer.isDangerous() ? Verdict.DANGEROUS : Verdict.ALLOWED;
    }

    private Answer ask(String url) {
        try {
            return google.get()
                    .uri("/v5/urls:search?alt=json&urls={url}", url)
                    .retrieve()
                    .body(Answer.class);
        } catch (HttpClientErrorException.BadRequest e) {
            if (e.getResponseBodyAsString().contains("API_KEY_INVALID")) {
                throw e;
            }
            log.warn("Google Safe Browsing does not check this kind of URL: {}", e.getMessage());
            return new Answer(null, null); // Asking again would not help.
        }
    }

    private String recall(String key) {
        try {
            return redis.opsForValue().get(key);
        } catch (DataAccessException e) {
            return null;
        }
    }

    /** Google requires that its answers are reused for as long as it says, for example "300s". */
    private void remember(String key, Answer answer) {
        try {
            redis.opsForValue().set(key, answer.isDangerous() ? DANGEROUS : SAFE,
                    Duration.parse("PT" + answer.cacheDuration()));
        } catch (DataAccessException | DateTimeParseException e) {
            log.debug("The answer of Google Safe Browsing was not cached", e);
        }
    }
}
