package com.erez.shortener.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("shortener")
public record WriteServiceProperties(
        @NotNull @Valid Counter counter,
        @NotNull @Valid Cleanup cleanup,
        @NotNull @Valid SafeBrowsing safeBrowsing) {

    public record Counter(@Positive int blockSize) {}

    public record Cleanup(@NotNull Duration retention, @Positive int batchSize) {}

    public record SafeBrowsing(@NotNull URI url, @NotNull String apiKey) {}
}
