package com.erez.shortener.scheduler;

import com.erez.shortener.config.WriteServiceProperties;
import com.erez.shortener.repository.UrlWriteRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ExpiredUrlCleanup {

    private static final Logger log = LoggerFactory.getLogger(ExpiredUrlCleanup.class);

    private final UrlWriteRepository urls;
    private final WriteServiceProperties.Cleanup settings;
    private final Clock clock;

    public ExpiredUrlCleanup(UrlWriteRepository urls, WriteServiceProperties properties, Clock clock) {
        this.urls = urls;
        this.settings = properties.cleanup();
        this.clock = clock;
    }

    @Scheduled(cron = "${shortener.cleanup.cron}")
    public void run() {
        Instant cutoff = clock.instant().minus(settings.retention());
        int total = 0;
        List<Long> deleted;
        do {
            deleted = urls.deleteExpiredBefore(cutoff, settings.batchSize());
            if (!deleted.isEmpty()) {
                urls.deleteStatistics(deleted);
            }
            total += deleted.size();
        } while (deleted.size() == settings.batchSize());
        if (total > 0) {
            log.info("Deleted {} expired URLs", total);
        }
    }
}
