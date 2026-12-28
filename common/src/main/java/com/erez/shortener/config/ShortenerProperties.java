package com.erez.shortener.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Settings that both services need. */
@Validated
@ConfigurationProperties("shortener")
public record ShortenerProperties(
        @NotNull URI baseUrl,
        @NotNull Duration redisCommandTimeout,
        @NotNull @Valid Cache cache) {

    public record Cache(@NotNull Duration ttl, @NotNull Duration negativeTtl) {}
}
