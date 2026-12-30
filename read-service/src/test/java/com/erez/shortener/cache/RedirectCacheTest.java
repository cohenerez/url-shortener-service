package com.erez.shortener.cache;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.model.ModerationStatus;
import com.erez.shortener.model.RedirectTarget;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class RedirectCacheTest extends IntegrationTest {

    @Test
    void ignoresOlderVersions() {
        cache.put("link", version(10));
        cache.put("link", version(9));
        assertThat(cached("link")).isEqualTo(version(10));
    }

    /** The loaders stand for a reader that is overtaken by a change after it queried the database. */
    @Test
    void slowReaderCannotUndoAChange() {
        cache.get("updated", code -> {
            cache.put(code, version(1));
            return version(0);
        });
        cache.get("deleted", code -> {
            cache.putDeleted(code, version(0));
            return version(0);
        });
        cache.get("created", code -> {
            cache.put(code, version(0));
            return RedirectTarget.MISSING;
        });

        assertThat(cached("updated")).isEqualTo(version(1));
        assertThat(cached("deleted")).isEqualTo(RedirectTarget.MISSING);
        assertThat(cached("created")).isEqualTo(version(0));
    }

    @Test
    void readerReplacesAnOlderEntry() {
        cache.get("link", code -> {
            cache.put(code, version(0)); // Arrives late.
            return version(1);
        });
        assertThat(cached("link")).isEqualTo(version(1));
    }

    @Test
    void expiredLinkStillKeepsOlderVersionsOut() throws Exception {
        cache.put("link", new RedirectTarget(1, 1, TARGET, Instant.now().plusMillis(100), ModerationStatus.ACTIVE));
        Thread.sleep(150);
        cache.put("link", version(0));
        assertThat(cached("link").version()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(names = "BLOCKED", mode = EnumSource.Mode.EXCLUDE)
    void keepsTheWholeTarget(ModerationStatus status) {
        RedirectTarget target = new RedirectTarget(1, 2, TARGET, Instant.ofEpochMilli(3), status);
        cache.put("link", target);
        assertThat(cached("link")).isEqualTo(target);
    }

    private static RedirectTarget version(long version) {
        return new RedirectTarget(1, version, "https://example.com/" + version, null, ModerationStatus.ACTIVE);
    }

    private RedirectTarget cached(String code) {
        return cache.get(code, missing -> {
            throw new AssertionError(missing + " is not cached");
        });
    }
}
