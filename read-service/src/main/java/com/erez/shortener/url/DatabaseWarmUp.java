package com.erez.shortener.url;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * Opens the database connections before the service reports that it is ready. Otherwise the first
 * visitors would trigger that, and under load many of them would time out while waiting.
 */
@Component
class DatabaseWarmUp implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseWarmUp.class);

    private final UrlReadRepository urls;

    DatabaseWarmUp(UrlReadRepository urls) {
        this.urls = urls;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            urls.findByCode("");
        } catch (DataAccessException e) {
            // Start anyway: cached links work without the database.
            log.warn("The database is not reachable yet: {}", e.getMessage());
        }
    }
}
