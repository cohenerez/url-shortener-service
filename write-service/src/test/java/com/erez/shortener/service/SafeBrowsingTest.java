package com.erez.shortener.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.SafeBrowsingStub;
import com.erez.shortener.config.WriteServiceProperties;
import com.erez.shortener.model.ModerationStatus;
import com.erez.shortener.service.SafeBrowsing.Verdict;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.web.client.RestClient;

class SafeBrowsingTest extends IntegrationTest {

    @Autowired private CircuitBreakerFactory<?, ?> circuitBreakers;
    @Autowired private CircuitBreakerRegistry registry;
    @Value("${shortener.safe-browsing.url}") private URI google;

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
        create(Map.of("longUrl", SafeBrowsingStub.FAILS, "customAlias", "fails"), 201);
        create(Map.of("longUrl", SafeBrowsingStub.HANGS, "customAlias", "hangs"), 201);
        assertThat(GOOGLE.requests).hasSize(2);
        assertThat(cached("fails").status()).isEqualTo(ModerationStatus.PENDING);
        assertThat(cached("hangs").status()).isEqualTo(ModerationStatus.PENDING);

        api("PUT", "/api/v1/urls/fails", apiKey, Map.of("longUrl", TARGET));
        assertThat(cached("fails").status()).isEqualTo(ModerationStatus.ACTIVE);
        api("PUT", "/api/v1/urls/fails", apiKey, Map.of("longUrl", SafeBrowsingStub.FAILS));
        assertThat(cached("fails").status()).isEqualTo(ModerationStatus.PENDING);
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
            create(Map.of("longUrl", SafeBrowsingStub.REFUSED + i, "customAlias", "refused" + i), 201);
        }
        create(Map.of("longUrl", SafeBrowsingStub.DANGEROUS), 400);
        assertThat(cached("refused0").status()).as("asking again would not help").isEqualTo(ModerationStatus.ACTIVE);
    }

    @Test
    void sendsNothingWithoutAKey() {
        assertThat(withKey("").check(SafeBrowsingStub.DANGEROUS)).isEqualTo(Verdict.ALLOWED);
        assertThat(GOOGLE.requests).isEmpty();
    }

    @Test
    void aWrongKeyIsNotTakenForAnAnswer() {
        assertThat(withKey("wrong").check(TARGET)).isEqualTo(Verdict.NO_ANSWER);
    }

    private SafeBrowsing withKey(String key) {
        return new SafeBrowsing(RestClient.builder(), circuitBreakers, redis, new WriteServiceProperties(
                null, null, new WriteServiceProperties.SafeBrowsing(google, key)));
    }
}
