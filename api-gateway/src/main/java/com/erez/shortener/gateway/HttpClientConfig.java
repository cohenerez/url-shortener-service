package com.erez.shortener.gateway;

import java.time.Duration;
import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class HttpClientConfig {

    /**
     * Finds a service again soon after it restarts at a new address. By default, addresses are
     * remembered for as long as the DNS server allows, which is 10 minutes in Docker.
     */
    @Bean
    HttpClientCustomizer followAddressChanges() {
        return client -> client.resolver(dns -> dns.cacheMaxTimeToLive(Duration.ofSeconds(5)));
    }
}
