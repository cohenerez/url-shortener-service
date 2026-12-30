package com.erez.shortener.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.SafeBrowsingStub;
import com.erez.shortener.exception.ApiException;
import com.erez.shortener.model.ModerationStatus;
import com.erez.shortener.model.ShortUrl;
import com.erez.shortener.repository.UrlWriteRepository;
import com.erez.shortener.service.ModerationService;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Links that were created while Google did not answer. */
class PendingUrlCheckTest extends IntegrationTest {

    @Autowired private PendingUrlCheck pendingCheck;
    @Autowired private UrlWriteRepository urls;
    @Autowired private ModerationService moderation;
    @Autowired private CircuitBreakerRegistry registry;

    @BeforeEach
    void createLinksWhileGoogleIsDown() throws Exception {
        registry.circuitBreaker("google").reset();
        GOOGLE.down = true;
        create(Map.of("longUrl", TARGET, "customAlias", "good"), 201);
        create(Map.of("longUrl", SafeBrowsingStub.DANGEROUS, "customAlias", "bad"), 201);
    }

    @AfterEach
    void repairGoogle() {
        GOOGLE.down = false;
        registry.circuitBreaker("google").reset();
    }

    @Test
    void dangerousOnesAreSuspendedWhenGoogleIsBack() throws Exception {
        assertStatus("good", ModerationStatus.PENDING);
        assertStatus("bad", ModerationStatus.PENDING);
        pendingCheck.run();
        assertStatus("bad", ModerationStatus.PENDING);

        assertThat(api("POST", "/api/v1/reports", null, Map.of("code", "bad", "reason", "SPAM")).statusCode())
                .isEqualTo(204);
        GOOGLE.down = false;
        pendingCheck.run();
        assertStatus("good", ModerationStatus.ACTIVE);
        assertStatus("bad", ModerationStatus.SUSPENDED);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM abuse_reports", Long.class)).as("handled").isZero();
    }

    @Test
    void oneUrlThatAlwaysFailsDoesNotHoldUpTheOthers() throws Exception {
        jdbc.update("UPDATE urls SET long_url = ? WHERE code = 'good'", SafeBrowsingStub.FAILS);
        GOOGLE.down = false;
        for (int i = 0; i < 30; i++) {
            registry.circuitBreaker("google").reset();
            pendingCheck.run();
        }
        assertStatus("good", ModerationStatus.PENDING);
        assertStatus("bad", ModerationStatus.SUSPENDED);
    }

    @Test
    void doesNotUndoWhatHappenedInTheMeantime() throws Exception {
        ShortUrl good = urls.findByCode("good").orElseThrow();
        moderation.suspend("good");
        moderation.finishCheck(good, false);
        assertStatus("good", ModerationStatus.SUSPENDED);

        ShortUrl bad = urls.findByCode("bad").orElseThrow();
        api("PUT", "/api/v1/urls/bad", apiKey, Map.of("longUrl", TARGET));
        moderation.finishCheck(bad, true);
        assertStatus("bad", ModerationStatus.PENDING);

        api("DELETE", "/api/v1/urls/bad", apiKey, null);
        moderation.finishCheck(bad, true);
        assertThat(urls.findByCode("bad")).isEmpty();
    }

    @Test
    void isRepeatedIfVisitorsWouldNotSeeTheResult() throws Exception {
        ShortUrl checked = urls.findByCode("bad").orElseThrow();
        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            assertThatThrownBy(() -> moderation.finishCheck(checked, true)).isInstanceOf(ApiException.class);
        } finally {
            REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
        assertThat(urls.findByCode("bad").orElseThrow().getStatus()).isEqualTo(ModerationStatus.PENDING);

        GOOGLE.down = false;
        pendingCheck.run();
        assertStatus("bad", ModerationStatus.SUSPENDED);
    }

    private void assertStatus(String code, ModerationStatus status) {
        assertThat(urls.findByCode(code).orElseThrow().getStatus()).as(code).isEqualTo(status);
        assertThat(cached(code).status()).as(code + " in the cache").isEqualTo(status);
    }
}
