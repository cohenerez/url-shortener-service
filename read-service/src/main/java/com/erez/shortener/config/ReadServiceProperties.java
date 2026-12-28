package com.erez.shortener.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("shortener")
public record ReadServiceProperties(@NotNull @Valid Analytics analytics) {

    public record Analytics(@Positive int maxBufferedKeys) {}
}
