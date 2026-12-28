package com.erez.shortener.service;

import com.erez.shortener.config.ReadServiceProperties;
import com.erez.shortener.model.ClickKey;
import com.erez.shortener.repository.ClickStatsRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;


@Service
public class ClickRecorder {

    public static final String DIRECT = "direct";

    private static final Logger log = LoggerFactory.getLogger(ClickRecorder.class);
    private static final int BATCH_SIZE = 1000;
    private static final int MAX_REFERRER_LENGTH = 255;
    private static final Comparator<Map.Entry<ClickKey, Long>> BY_KEY = Map.Entry.comparingByKey(
            Comparator.comparingLong(ClickKey::urlId).thenComparing(ClickKey::day).thenComparing(ClickKey::referrer));

    private final ConcurrentHashMap<ClickKey, Long> pending = new ConcurrentHashMap<>();
    private final ReentrantLock flushLock = new ReentrantLock();
    private final ClickStatsRepository stats;
    private final int maxKeys;
    private final Clock clock;
    private final Counter dropped;

    public ClickRecorder(ClickStatsRepository stats, ReadServiceProperties properties, Clock clock, MeterRegistry meters) {
        this.stats = stats;
        this.maxKeys = properties.analytics().maxBufferedKeys();
        this.clock = clock;
        this.dropped = meters.counter("shortener.clicks.dropped");
    }

    public void record(long urlId, String referrerHeader) {
        add(new ClickKey(urlId, LocalDate.now(clock), referrerHost(referrerHeader)), 1);
    }

    @Scheduled(fixedDelayString = "${shortener.analytics.flush-interval}")
    @PreDestroy
    public void flush() {
        flushLock.lock();
        try {
            drain();
        } finally {
            flushLock.unlock();
        }
    }

    private void drain() {
        Map<ClickKey, Long> drained = new HashMap<>();
        for (ClickKey key : pending.keySet()) {
            Long clicks = pending.remove(key);
            if (clicks != null) {
                drained.put(key, clicks);
            }
        }
        List<Map.Entry<ClickKey, Long>> entries = drained.entrySet().stream().sorted(BY_KEY).toList();
        for (int from = 0; from < entries.size(); from += BATCH_SIZE) {
            List<Map.Entry<ClickKey, Long>> batch = entries.subList(from, Math.min(from + BATCH_SIZE, entries.size()));
            try {
                stats.add(batch);
            } catch (DataAccessException | TransactionException e) {
                log.warn("Could not save {} click totals, will retry: {}", batch.size(), e.getMessage());
                batch.forEach(entry -> add(entry.getKey(), entry.getValue()));
            }
        }
    }

    private void add(ClickKey key, long clicks) {
        if (pending.size() >= maxKeys && !pending.containsKey(key)) {
            dropped.increment(clicks);
            return;
        }
        pending.merge(key, clicks, Long::sum);
    }

    static String referrerHost(String header) {
        if (header == null || header.isBlank()) {
            return DIRECT;
        }
        try {
            String host = URI.create(header.strip()).getHost();
            return host == null || host.length() > MAX_REFERRER_LENGTH ? DIRECT : host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return DIRECT;
        }
    }
}
