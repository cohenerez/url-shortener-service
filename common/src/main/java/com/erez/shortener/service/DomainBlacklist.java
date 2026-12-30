package com.erez.shortener.service;

import com.erez.shortener.model.BlockedDomain;
import com.erez.shortener.repository.BlockedDomainRepository;
import jakarta.annotation.PostConstruct;
import java.net.URI;
import java.util.Locale;
import java.util.Set;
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

    private final BlockedDomainRepository repository;
    private volatile Set<String> domains = Set.of();

    public DomainBlacklist(BlockedDomainRepository repository) {
        this.repository = repository;
    }

    @PostConstruct
    @Scheduled(fixedDelayString = "${shortener.blacklist-refresh-interval}")
    public void refresh() {
        try {
            domains = repository.findAll().stream()
                    .map(BlockedDomain::getDomain)
                    .collect(Collectors.toUnmodifiableSet());
        } catch (DataAccessException | TransactionException e) {
            log.warn("Could not refresh the domain blacklist, using the last one: {}", e.getMessage());
        }
    }

    public boolean blocks(String url) {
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
