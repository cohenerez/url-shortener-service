package com.erez.shortener.gateway.config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
class CircuitBreakerLog {

    private static final Logger log = LoggerFactory.getLogger(CircuitBreakerLog.class);

    CircuitBreakerLog(CircuitBreakerRegistry circuitBreakers) {
        circuitBreakers.getEventPublisher().onEntryAdded(added -> added.getAddedEntry().getEventPublisher()
                .onStateTransition(change ->
                        log.warn("{}: {}", change.getCircuitBreakerName(), change.getStateTransition())));
    }
}
