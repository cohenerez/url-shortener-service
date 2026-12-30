package com.erez.shortener.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.cache.RedirectCache;
import com.erez.shortener.config.ShortenerProperties;
import com.erez.shortener.model.ModerationStatus;
import com.erez.shortener.model.RedirectTarget;
import com.erez.shortener.repository.UrlWriteRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Two changes to one link, where the first to reach the database is the last to reach the cache. */
class UrlWriteServiceTest extends IntegrationTest {

    private static final String OLD = "https://example.com/old";
    private static final String NEW = "https://example.com/new";

    @Autowired private UrlWriteService service;
    @Autowired private UrlWriteRepository urls;
    @Autowired private CounterService counter;
    @Autowired private LongUrlValidator validator;
    @Autowired private WebsiteCheck websites;
    @Autowired private ModerationService moderation;
    @Autowired private ShortenerProperties properties;
    private long userId;

    @BeforeEach
    void createLink() throws Exception {
        createAlias("link");
        userId = jdbc.queryForObject("SELECT id FROM users", Long.class);
    }

    @Test
    void lateUpdateCannotUndoANewerOne() {
        overtakenBy(() -> service.update(userId, "link", NEW, null)).update(userId, "link", OLD, null);
        assertThat(cached("link").longUrl()).isEqualTo(NEW);
    }

    @Test
    void lateUpdateCannotBringBackADeletedLink() {
        overtakenBy(() -> service.delete(userId, "link")).update(userId, "link", OLD, null);
        assertThat(cached("link")).isEqualTo(RedirectTarget.MISSING);
    }

    @Test
    void lateDeleteCannotHideANewLink() {
        overtakenBy(() -> service.create(userId, NEW, "link", null)).delete(userId, "link");
        assertThat(cached("link").longUrl()).isEqualTo(NEW);
    }

    @Test
    void lateUpdateCannotUndoASuspension() {
        overtakenBy(() -> moderation.suspend("link")).update(userId, "link", OLD, null);
        assertThat(cached("link").status()).isEqualTo(ModerationStatus.SUSPENDED);
    }

    /** A service that is interrupted by a newer change between the database and the cache. */
    private UrlWriteService overtakenBy(Runnable newerChange) {
        return new UrlWriteService(urls, counter, validator, websites, new RedirectCache(redis, properties) {
            @Override
            public boolean put(String code, RedirectTarget target) {
                newerChange.run();
                return super.put(code, target);
            }

            @Override
            public void putDeleted(String code, RedirectTarget deleted) {
                newerChange.run();
                super.putDeleted(code, deleted);
            }
        });
    }
}
