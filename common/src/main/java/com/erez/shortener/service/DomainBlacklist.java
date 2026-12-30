package com.erez.shortener.service;

import com.erez.shortener.model.BlockedDomain;
import com.erez.shortener.model.ModerationStatus;
import com.erez.shortener.model.RedirectTarget;
import com.erez.shortener.repository.BlockedDomainRepository;
import jakarta.annotation.PostConstruct;
import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

/** Kept in memory, because every redirect checks it. */
@Service
public class DomainBlacklist {

    private static final Logger log = LoggerFactory.getLogger(DomainBlacklist.class);

    private record Loaded(long number, Set<String> domains) {}

    private final BlockedDomainRepository repository;
    private final AtomicLong started = new AtomicLong();
    private final AtomicReference<Loaded> newest = new AtomicReference<>(new Loaded(0, Set.of()));

    public DomainBlacklist(BlockedDomainRepository repository) {
        this.repository = repository;
    }

    /** Not a fixed delay: all those timers share one thread, so slow work such as saving clicks would delay it. */
    @PostConstruct
    @Scheduled(fixedRateString = "${shortener.blacklist-refresh-interval}")
    public void refresh() {
        long number = started.incrementAndGet();
        try {
            Set<String> domains = repository.findAll().stream()
                    .map(BlockedDomain::getDomain)
                    .collect(Collectors.toUnmodifiableSet());
            // A slow, older answer must not replace a newer one.
            newest.accumulateAndGet(new Loaded(number, domains), (a, b) -> a.number() > b.number() ? a : b);
        } catch (DataAccessException | TransactionException e) {
            log.warn("Could not refresh the domain blacklist, using the last one: {}", e.getMessage());
        }
    }

    /** The status that counts now, for all links in both services. */
    public ModerationStatus statusOf(RedirectTarget target) {
        return blocks(target.longUrl()) ? ModerationStatus.BLOCKED : target.status();
    }

    public boolean blocks(String url) {
        Set<String> domains = newest.get().domains();
        String host = URI.create(url).getHost();
        String domain = host == null ? "" : normalize(host);
        while (!domains.contains(domain)) {
            int dot = domain.indexOf('.');
            if (dot < 0) {
                return false;
            }
            domain = domain.substring(dot + 1);
        }
        return true;
    }

    /** "Example.com." is the same website as "example.com". */
    public static String normalize(String domain) {
        String lower = domain.toLowerCase(Locale.ROOT);
        return lower.endsWith(".") ? lower.substring(0, lower.length() - 1) : lower;
    }
}
