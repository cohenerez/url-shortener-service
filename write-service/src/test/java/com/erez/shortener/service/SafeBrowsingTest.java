package com.erez.shortener.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.SafeBrowsingStub;
import com.erez.shortener.config.WriteServiceProperties;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.web.client.RestClient;

class SafeBrowsingTest extends IntegrationTest {

    @Autowired private CircuitBreakerFactory<?, ?> circuitBreakers;
    @Autowired private CircuitBreakerRegistry registry;

    @BeforeEach
    void startWithAWorkingGoogle() {
        registry.circuitBreaker("google").reset();
        GOOGLE.requests.clear();
    }

    @Test
    void refusesDangerousWebsites() throws Exception {
        String detail = create(Map.of("longUrl", SafeBrowsingStub.DANGEROUS), 400).get("detail").asText();
        assertThat(detail).contains("may be dangerous", "Advisory provided by Google");

        createAlias("harmless");
        assertThat(api("PUT", "/api/v1/urls/harmless", apiKey, Map.of("longUrl", SafeBrowsingStub.DANGEROUS))
                .statusCode()).isEqualTo(400);
        assertThat(cached("harmless").longUrl()).isEqualTo(TARGET);
    }

    @Test
    void asksOnceAndSendsTheWholeUrlButNotTheKeyInTheAddress() throws Exception {
        String url = "https://example.com/a%20b?c=d&e=f";
        create(Map.of("longUrl", url), 201);
        create(Map.of("longUrl", url), 201);

        assertThat(GOOGLE.requests).hasSize(1);
        SafeBrowsingStub.Request request = GOOGLE.requests.getFirst();
        assertThat(request.apiKey()).isEqualTo("test-key");
        assertThat(request.address()).isEqualTo(
                "/v5/urls:search?alt=json&urls=https%3A%2F%2Fexample.com%2Fa%2520b%3Fc%3Dd%26e%3Df");
    }

    @Test
    void linksCanBeCreatedWhileGoogleFails() throws Exception {
        create(Map.of("longUrl", SafeBrowsingStub.FAILS), 201);
        create(Map.of("longUrl", SafeBrowsingStub.HANGS), 201);
        assertThat(GOOGLE.requests).hasSize(2);
    }

    @Test
    void stopsAskingWhileGoogleFailsAndThenTriesAgain() throws Exception {
        for (int i = 0; i < 10; i++) {
            create(Map.of("longUrl", SafeBrowsingStub.FAILS + i), 201);
        }
        assertThat(GOOGLE.requests).hasSize(5);
        create(Map.of("longUrl", SafeBrowsingStub.DANGEROUS), 201);

        Thread.sleep(1100);
        create(Map.of("longUrl", SafeBrowsingStub.DANGEROUS), 400);
    }

    @Test
    void someFailuresDoNotSwitchTheCheckOff() throws Exception {
        for (int i = 0; i < 5; i++) {
            create(Map.of("longUrl", TARGET + i), 201);
        }
        for (int i = 0; i < 10; i++) {
            create(Map.of("longUrl", SafeBrowsingStub.FAILS + i), 201);
        }
        create(Map.of("longUrl", SafeBrowsingStub.DANGEROUS), 400);
    }

    @Test
    void refusedUrlsDoNotSwitchTheCheckOff() throws Exception {
        for (int i = 0; i < 10; i++) {
            create(Map.of("longUrl", SafeBrowsingStub.REFUSED + i), 201);
        }
        create(Map.of("longUrl", SafeBrowsingStub.DANGEROUS), 400);
    }

    @Test
    void sendsNothingWithoutAKey() {
        SafeBrowsing off = new SafeBrowsing(RestClient.builder(), circuitBreakers, redis, new WriteServiceProperties(
                null, null, new WriteServiceProperties.SafeBrowsing(URI.create("http://localhost:1"), "")));
        assertThat(off.isDangerous(SafeBrowsingStub.DANGEROUS)).isFalse();
        assertThat(GOOGLE.requests).isEmpty();
    }
}
