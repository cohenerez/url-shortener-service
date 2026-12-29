package com.erez.shortener.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.model.RedirectTarget;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;

class RedirectTest extends IntegrationTest {

    @Test
    void redirectsWithoutBrowserCaching() throws Exception {
        addUrl("fresh");
        HttpResponse<String> response = visit("fresh");

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).contains(TARGET);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
    }

    @Test
    void secondVisitIsServedFromTheCache() throws Exception {
        addUrl("popular");
        assertThat(visit("popular").statusCode()).isEqualTo(302);

        jdbc.update("DELETE FROM urls");
        assertThat(visit("popular").headers().firstValue("Location")).contains(TARGET);
    }

    @Test
    void aliasWorksRightAfterItWasMissed() throws Exception {
        assertThat(visit("soon").statusCode()).isEqualTo(404);
        cache.put("soon", new RedirectTarget(1, 0, TARGET, null)); // As write-service does.
        assertThat(visit("soon").statusCode()).isEqualTo(302);
    }

    @Test
    void expiredUrlIsGone() throws Exception {
        addUrl("brief");
        jdbc.update("UPDATE urls SET expires_at = now() + interval '10 minutes'");
        assertThat(visit("brief").statusCode()).isEqualTo(302);

        jdbc.update("UPDATE urls SET expires_at = now() - interval '1 minute'");
        redis.delete("shortener:url:v2:brief");
        assertThat(visit("brief").statusCode()).isEqualTo(410);
        assertThat(visit("brief").statusCode()).as("from the cache").isEqualTo(410);
    }

    @Test
    void cachedLinksWorkWhileTheDatabaseHangs() throws Exception {
        addUrl("cached");
        addUrl("uncached");
        visit("cached");
        POSTGRES.getDockerClient().pauseContainerCmd(POSTGRES.getContainerId()).exec();
        try {
            assertThat(visit("cached").statusCode()).isEqualTo(302);
            assertThat(visit("uncached").statusCode()).isEqualTo(503);
        } finally {
            POSTGRES.getDockerClient().unpauseContainerCmd(POSTGRES.getContainerId()).exec();
        }
        assertThat(visit("uncached").statusCode()).as("recovers by itself").isEqualTo(302);
    }

    @Test
    void keepsWorkingWhileRedisHangs() throws Exception {
        addUrl("outage");
        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            assertThat(visit("outage").statusCode()).isEqualTo(302);
            assertThat(visit("unknown").statusCode()).isEqualTo(404);
        } finally {
            REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
    }
}
