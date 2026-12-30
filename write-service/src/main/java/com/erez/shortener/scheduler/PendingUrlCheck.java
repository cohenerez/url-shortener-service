package com.erez.shortener.scheduler;

import com.erez.shortener.model.ShortUrl;
import com.erez.shortener.repository.UrlWriteRepository;
import com.erez.shortener.service.ModerationService;
import com.erez.shortener.service.SafeBrowsing;
import com.erez.shortener.service.SafeBrowsing.Verdict;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Asks Google again about links that were saved while it did not answer. */
@Component
public class PendingUrlCheck {

    private static final Limit BATCH = Limit.of(100);

    private final UrlWriteRepository urls;
    private final SafeBrowsing safeBrowsing;
    private final ModerationService moderation;

    public PendingUrlCheck(UrlWriteRepository urls, SafeBrowsing safeBrowsing, ModerationService moderation) {
        this.urls = urls;
        this.safeBrowsing = safeBrowsing;
        this.moderation = moderation;
    }

    @Scheduled(fixedDelayString = "${shortener.safe-browsing.retry-interval}")
    public void run() {
        List<ShortUrl> batch;
        do {
            batch = urls.findPending(BATCH);
            for (ShortUrl url : batch) {
                Verdict verdict = safeBrowsing.check(url.getLongUrl());
                if (verdict == Verdict.NO_ANSWER) {
                    return;
                }
                moderation.finishCheck(url, verdict == Verdict.DANGEROUS);
            }
        } while (!batch.isEmpty());
    }
}
