package com.erez.shortener.gateway.config;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class HttpClientConfig {


    @Bean
    HttpClientCustomizer followAddressChanges() {
        return client -> client.resolver(dns -> dns.cacheMaxTimeToLive(Duration.ofSeconds(5)));
    }

    @Bean
    HttpClientCustomizer answerTimeout(@Value("${gateway.answer-timeout}") Duration timeout) {
        return client -> client.responseTimeout(timeout);
    }
}
