package com.erez.shortener.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.model.RedirectTarget;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class UrlWriteApiTest extends IntegrationTest {

    @Test
    void createReturnsTheShortUrl() throws Exception {
        JsonNode created = create(Map.of("longUrl", TARGET), 201);
        String code = created.get("code").asText();

        assertThat(code).matches("0[A-Za-z0-9]{6}");
        assertThat(created.get("shortUrl").asText()).isEqualTo("https://sho.rt/" + code);
        assertThat(created.get("longUrl").asText()).isEqualTo(TARGET);
        assertThat(created.get("expiresAt").isNull()).isTrue();
    }

    @Test
    void sameLongUrlGetsSeparateCodes() throws Exception {
        assertThat(createGenerated()).isNotEqualTo(createGenerated());
    }

    @Test
    void aliasIsUniqueEvenUnderConcurrency() throws Exception {
        List<Integer> statuses = inParallel(20, () ->
                api("POST", "/api/v1/urls", apiKey, Map.of("longUrl", TARGET, "customAlias", "popular")).statusCode());

        assertThat(statuses).filteredOn(status -> status == 201).hasSize(1);
        assertThat(statuses).filteredOn(status -> status == 409).hasSize(19);
    }

    @Test
    void rejectsInvalidInput() throws Exception {
        create(Map.of("longUrl", ""), 400);
        create(Map.of("longUrl", "javascript:alert(1)"), 400);
        create(Map.of("longUrl", TARGET, "customAlias", ""), 400);
        create(Map.of("longUrl", TARGET, "customAlias", "0abcdef"), 400);
        create(Map.of("longUrl", TARGET, "customAlias", "API"), 400);
        create(Map.of("longUrl", TARGET, "customAlias", "a/b"), 400);
        create(Map.of("longUrl", TARGET, "expiresAt", "tomorrow"), 400);
        create(Map.of("longUrl", TARGET, "expiresAt", 1_900_000_000_000L), 400);
        assertThat(api("POST", "/api/v1/users", null, Map.of("name", "a\0b")).statusCode()).isEqualTo(400);

        JsonNode problem = create(Map.of("longUrl", TARGET, "expiresAt", "2020-01-01T00:00:00Z"), 400);
        assertThat(problem.get("detail").asText()).contains("expiresAt");
    }

    @Test
    void onlyTheOwnerCanChangeAUrl() throws Exception {
        createAlias("private");
        Map<String, String> change = Map.of("longUrl", "https://evil.example");

        assertThat(api("PUT", "/api/v1/urls/private", null, change).statusCode()).isEqualTo(401);
        assertThat(api("PUT", "/api/v1/urls/private", "wrong", change).statusCode()).isEqualTo(401);
        String other = register();
        assertThat(api("PUT", "/api/v1/urls/private", other, change).statusCode()).isEqualTo(404);
        assertThat(api("DELETE", "/api/v1/urls/private", other, null).statusCode()).isEqualTo(404);
        assertThat(cached("private").longUrl()).isEqualTo(TARGET);
    }

    @Test
    void changesReachTheCacheAtOnce() throws Exception {
        cache.get("mine", code -> RedirectTarget.MISSING); // As if someone had tried the link before it existed.
        createAlias("mine");
        assertThat(cached("mine").longUrl()).isEqualTo(TARGET);

        assertThat(api("PUT", "/api/v1/urls/mine", apiKey, Map.of("longUrl", "https://example.org/new")).statusCode())
                .isEqualTo(200);
        assertThat(cached("mine").longUrl()).isEqualTo("https://example.org/new");

        assertThat(api("DELETE", "/api/v1/urls/mine", apiKey, null).statusCode()).isEqualTo(204);
        assertThat(cached("mine")).isEqualTo(RedirectTarget.MISSING);
        assertThat(api("DELETE", "/api/v1/urls/mine", apiKey, null).statusCode()).isEqualTo(404);
    }

    @Test
    void simultaneousUpdatesAllSucceed() throws Exception {
        createAlias("busy");
        AtomicInteger number = new AtomicInteger();
        List<Integer> statuses = inParallel(20, () -> api("PUT", "/api/v1/urls/busy", apiKey,
                Map.of("longUrl", "https://example.org/" + number.incrementAndGet())).statusCode());

        assertThat(statuses).containsOnly(200);
        assertThat(cached("busy").longUrl())
                .isEqualTo(jdbc.queryForObject("SELECT long_url FROM urls", String.class));
    }

    @Test
    void deletingAUrlDeletesItsStatistics() throws Exception {
        createAlias("keep");
        createAlias("drop");
        addClicks();
        api("DELETE", "/api/v1/urls/drop", apiKey, null);
        assertThat(codesWithClicks()).containsExactly("keep");
    }

    @Test
    void aliasesWorkWhileRedisHangs() throws Exception {
        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            createAlias("outage");
        } finally {
            REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
    }
}
