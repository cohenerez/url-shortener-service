package com.erez.shortener.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.model.ModerationStatus;
import com.erez.shortener.model.RedirectTarget;
import com.erez.shortener.service.ClickRecorder;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

class RedirectTest extends IntegrationTest {

    @Autowired private ClickRecorder clicks;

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
        cache.put("soon", new RedirectTarget(1, 0, TARGET, null, ModerationStatus.ACTIVE)); // As write-service does.
        assertThat(visit("soon").statusCode()).isEqualTo(302);
    }

    @Test
    void expiredUrlIsGone() throws Exception {
        addUrl("brief");
        jdbc.update("UPDATE urls SET expires_at = now() + interval '10 minutes'");
        assertThat(visit("brief").statusCode()).isEqualTo(302);

        jdbc.update("UPDATE urls SET expires_at = now() - interval '1 minute'");
        redis.delete("shortener:url:v3:brief");
        assertThat(visit("brief").statusCode()).isEqualTo(410);
        assertThat(visit("brief").statusCode()).as("from the cache").isEqualTo(410);
    }

    /** From the database and from the cache. Only visits that are let through count as clicks. */
    @ParameterizedTest
    @EnumSource
    void everyStatusIsEnforced(ModerationStatus status) throws Exception {
        addUrl("link");
        int expected = switch (status) {
            case ACTIVE -> 302;
            case PENDING -> {
                jdbc.update("UPDATE urls SET status = 'PENDING'");
                yield 302;
            }
            case SUSPENDED -> {
                jdbc.update("UPDATE urls SET status = 'SUSPENDED', suspended_at = now()");
                yield 403;
            }
            case BLOCKED -> {
                jdbc.update("INSERT INTO blocked_domains VALUES ('example.com')");
                blacklist.refresh();
                yield 403;
            }
        };
        assertThat(visit("link").statusCode()).isEqualTo(expected);
        assertThat(visit("link").statusCode()).as("from the cache").isEqualTo(expected);

        clicks.flush();
        assertThat(jdbc.queryForObject("SELECT coalesce(sum(clicks), 0) FROM click_stats", Long.class))
                .isEqualTo(expected == 302 ? 2 : 0);
    }

    @Test
    void suspendedUrlIsRefused() throws Exception {
        addUrl("harmful");
        jdbc.update("UPDATE urls SET status = 'SUSPENDED', suspended_at = now()");
        assertThat(visit("harmful").statusCode()).isEqualTo(403);

        jdbc.update("DELETE FROM urls");
        HttpResponse<String> response = visit("harmful");
        assertThat(response.statusCode()).as("from the cache").isEqualTo(403);
        assertThat(response.body()).contains("suspended").doesNotContain(TARGET);
    }

    @Test
    void blockingAWebsiteStopsItsExistingLinks() throws Exception {
        addUrl("cached");
        addUrl("uncached");
        visit("cached");
        jdbc.update("INSERT INTO blocked_domains VALUES ('example.com')");
        blacklist.refresh();
        assertThat(visit("cached").statusCode()).isEqualTo(403);
        assertThat(visit("uncached").statusCode()).isEqualTo(403);

        jdbc.update("DELETE FROM blocked_domains");
        blacklist.refresh();
        assertThat(visit("cached").statusCode()).isEqualTo(302);
    }

    @Test
    void cachedLinksWorkWhileTheDatabaseHangs() throws Exception {
        addUrl("cached");
        addUrl("uncached");
        visit("cached");
        POSTGRES.getDockerClient().pauseContainerCmd(POSTGRES.getContainerId()).exec();
        try {
            assertThat(visit("cached").statusCode()).isEqualTo(302);
            assertThat(visit("cached", "Cookie", "session=any").statusCode()).isEqualTo(302);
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
