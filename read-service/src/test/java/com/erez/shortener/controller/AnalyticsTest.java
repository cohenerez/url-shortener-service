package com.erez.shortener.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.model.ClickKey;
import com.erez.shortener.repository.ClickStatsRepository;
import com.erez.shortener.service.ClickRecorder;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class AnalyticsTest extends IntegrationTest {

    @Autowired private ClickRecorder clicks;
    @Autowired private ClickStatsRepository stats;
    @Autowired private TransactionTemplate transaction;

    @Test
    void countsClicksByDayAndReferrer() throws Exception {
        addUrl("stats");
        visit("stats");
        visit("stats", "Referer", "https://News.example.com/article?user=secret");
        clicks.flush();
        visit("stats", "Referer", "https://news.example.com/");
        assertThat(send("HEAD", "/stats").statusCode()).as("not a click").isEqualTo(302);
        clicks.flush();

        JsonNode result = analytics("stats", "");
        assertThat(result.get("totalClicks").asLong()).isEqualTo(3);
        assertThat(result.get("clicksByDay")).hasSize(1);
        assertThat(result.get("topReferrers").toString()).isEqualTo(
                "[{\"referrer\":\"news.example.com\",\"clicks\":2},{\"referrer\":\"direct\",\"clicks\":1}]");

        assertThat(analytics("stats", "?from=2020-01-01&to=2020-12-31").get("totalClicks").asLong()).isZero();
    }

    @Test
    void rejectsImpossibleDateRanges() throws Exception {
        addUrl("range");
        for (String query : new String[] {
                "from=2024-02-01&to=2024-01-01", "to=-999999999-01-01", "from=-99999-01-01", "from=yesterday"}) {
            assertThat(get("/api/v1/urls/range/analytics?" + query).statusCode()).as(query).isEqualTo(400);
        }
    }

    @Test
    void reusedAliasDoesNotInheritClicks() throws Exception {
        addUrl("reused");
        visit("reused");
        jdbc.update("DELETE FROM urls");
        addUrl("reused");
        clicks.flush();

        assertThat(analytics("reused", "").get("totalClicks").asLong()).isZero();
    }

    /** Such a lock would write to the urls table for every link clicked, and make edits wait. */
    @Test
    void savingClicksDoesNotLockTheUrl() {
        long urlId = addUrl("busy");
        Integer deleted = transaction.execute(status -> {
            stats.add(List.of(entry(urlId, "a.example")));
            return CompletableFuture.supplyAsync(() -> jdbc.update("DELETE FROM urls WHERE id = ?", urlId))
                    .orTimeout(5, TimeUnit.SECONDS)
                    .join();
        });
        assertThat(deleted).isEqualTo(1);
    }

    @Test
    void clicksOnADeletedUrlAreNotSaved() throws Exception {
        addUrl("gone");
        visit("gone");
        jdbc.update("DELETE FROM urls");
        clicks.flush();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM click_stats", Long.class)).isZero();
    }

    private static Map.Entry<ClickKey, Long> entry(long urlId, String referrer) {
        return Map.entry(new ClickKey(urlId, LocalDate.now(), referrer), 1L);
    }

    private JsonNode analytics(String code, String query) throws Exception {
        return body(get("/api/v1/urls/" + code + "/analytics" + query));
    }
}
