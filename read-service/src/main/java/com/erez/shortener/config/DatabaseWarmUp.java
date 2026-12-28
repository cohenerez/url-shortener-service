package com.erez.shortener.config;

import com.erez.shortener.repository.UrlReadRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;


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
            log.warn("The database is not reachable yet: {}", e.getMessage());
        }
    }
}
