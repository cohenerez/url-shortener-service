package com.erez.shortener.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.TaskScheduler;

/** The admin page promises this, so it is tested with the real interval. */
class BlockingSpeedTest extends IntegrationTest {

    private static final Duration PROMISE = Duration.ofSeconds(5);

    @Autowired private TaskScheduler timers;

    @Test
    void blockedWebsitesStopWithinFiveSecondsEvenIfOtherTimersHang() throws Exception {
        CountDownLatch hanging = new CountDownLatch(1);
        CompletableFuture<Void> end = new CompletableFuture<>();
        timers.scheduleWithFixedDelay(() -> {
            hanging.countDown();
            end.join();
        }, Duration.ofHours(1));
        hanging.await();
        try {
            addUrl("link");
            assertThat(visit("link").statusCode()).isEqualTo(302);

            jdbc.update("INSERT INTO blocked_domains VALUES ('example.com')"); // As write-service does.
            assertThat(timeUntil(403)).isLessThan(PROMISE);

            jdbc.update("DELETE FROM blocked_domains");
            assertThat(timeUntil(302)).isLessThan(PROMISE);
        } finally {
            end.complete(null);
        }
    }

    private Duration timeUntil(int status) throws Exception {
        long start = System.nanoTime();
        Duration elapsed = Duration.ZERO;
        while (visit("link").statusCode() != status && elapsed.compareTo(PROMISE) < 0) {
            Thread.sleep(20);
            elapsed = Duration.ofNanos(System.nanoTime() - start);
        }
        return elapsed;
    }
}
