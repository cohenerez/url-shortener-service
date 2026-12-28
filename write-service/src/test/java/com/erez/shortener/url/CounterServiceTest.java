package com.erez.shortener.url;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Block size is 10 here, so 25 URLs always reserve more than one block. */
class CounterServiceTest extends IntegrationTest {

    @Test
    void concurrentCreatesGetDistinctCodes() throws Exception {
        assertThat(new HashSet<>(inParallel(200, this::createGenerated))).hasSize(200);
    }

    @Test
    void recoversWhenRedisLosesTheCounter() throws Exception {
        Set<String> codes = new HashSet<>();
        create25(codes);
        redis.delete(CounterService.KEY);
        create25(codes);
        assertThat(codes).hasSize(50);
    }

    @Test
    void recoversWhenRedisRollsBackToAnOlderValue() throws Exception {
        createGenerated();
        String older = redis.opsForValue().get(CounterService.KEY);
        Set<String> codes = new HashSet<>();
        create25(codes);
        redis.opsForValue().set(CounterService.KEY, older);
        create25(codes);
        assertThat(codes).hasSize(50);
    }

    private void create25(Set<String> codes) throws Exception {
        for (int i = 0; i < 25; i++) {
            codes.add(createGenerated());
        }
    }
}
