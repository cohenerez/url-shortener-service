package com.erez.shortener.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.erez.shortener.config.ReadServiceProperties;
import com.erez.shortener.model.ClickKey;
import com.erez.shortener.repository.ClickStatsRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.QueryTimeoutException;

class ClickRecorderTest {

    private final ClickStatsRepository stats = mock(ClickStatsRepository.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final Map<Long, Long> saved = new HashMap<>();
    private final ClickRecorder recorder = new ClickRecorder(stats,
            new ReadServiceProperties(new ReadServiceProperties.Analytics(2)),
            Clock.systemUTC(), meters);

    @Test
    void failedFlushIsRetriedWithoutLosingOrDoublingClicks() {
        recorder.record(1, null);
        recorder.record(1, null);
        doThrow(new QueryTimeoutException("down")).when(stats).add(any());
        recorder.flush();
        recorder.record(1, null);

        saveSuccessfully();
        recorder.flush();
        recorder.flush();
        assertThat(saved).isEqualTo(Map.of(1L, 3L));
    }

    @Test
    void bufferIsBoundedButKnownLinksKeepCounting() {
        recorder.record(1, null);
        recorder.record(2, null);
        recorder.record(3, null);
        recorder.record(1, null);

        saveSuccessfully();
        recorder.flush();
        assertThat(saved).isEqualTo(Map.of(1L, 2L, 2L, 1L));
        assertThat(meters.counter("shortener.clicks.dropped").count()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({
            "https://Example.com/a?b=c, example.com",
            "'', direct",
            "not a url, direct",
            "about:blank, direct",
            "android-app://com.google.android.gm/, com.google.android.gm"
    })
    void keepsOnlyTheReferrerHost(String header, String expected) {
        assertThat(ClickRecorder.referrerHost(header)).isEqualTo(expected);
    }

    private void saveSuccessfully() {
        doAnswer(call -> {
            List<Map.Entry<ClickKey, Long>> batch = call.getArgument(0);
            batch.forEach(entry -> saved.merge(entry.getKey().urlId(), entry.getValue(), Long::sum));
            return null;
        }).when(stats).add(any());
    }
}
