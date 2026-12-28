package com.erez.shortener.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The retention period is 30 days, and the batch size is 2 here. */
class ExpiredUrlCleanupTest extends IntegrationTest {

    @Autowired private ExpiredUrlCleanup cleanup;

    @Test
    void deletesOnlyUrlsPastTheRetentionPeriod() throws Exception {
        createAlias("forever");
        createAlias("recent");
        expire("recent", 29);
        for (int i = 1; i <= 5; i++) {
            createAlias("old" + i);
            expire("old" + i, 31);
        }

        addClicks();

        cleanup.run();

        assertThat(jdbc.queryForList("SELECT code FROM urls ORDER BY code", String.class))
                .containsExactly("forever", "recent");
        assertThat(codesWithClicks()).containsExactly("forever", "recent");
        createAlias("old1");
    }

    private void expire(String code, int daysAgo) {
        jdbc.update("UPDATE urls SET expires_at = now() - make_interval(days => ?) WHERE code = ?", daysAgo, code);
    }
}
