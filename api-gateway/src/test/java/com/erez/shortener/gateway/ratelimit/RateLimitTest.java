package com.erez.shortener.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.gateway.StubService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.GenericContainer;

/** One proxy is trusted here, so that a test can act as several clients. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "management.server.port=0", "gateway.trusted-proxies=1",
        "LOGINS_PER_MINUTE=3", "REPORTS_PER_MINUTE=3", "WRITES_PER_MINUTE=5", "READS_PER_MINUTE=20"
})
class RateLimitTest {

    @ServiceConnection(name = "redis")
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    private static final StubService SERVICE = new StubService("service");

    static {
        REDIS.start();
    }

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        registry.add("WRITE_SERVICE_URL", SERVICE::url);
        registry.add("READ_SERVICE_URL", SERVICE::url);
        registry.add("FRONTEND_URL", SERVICE::url);
    }

    @Autowired private WebTestClient client;
    @Autowired private ReactiveStringRedisTemplate redis;

    @BeforeEach
    void startClean() {
        redis.delete(redis.keys("request_rate_limiter*")).block(Duration.ofSeconds(5));
    }

    @Test
    void passwordGuessingIsStopped() {
        assertThat(statuses(10, HttpMethod.POST, "/api/v1/auth/login", "192.0.2.1"))
                .startsWith(200, 200, 200).endsWith(429, 429, 429);

        client.post().uri("/api/v1/auth/login").header("X-Forwarded-For", "192.0.2.1").exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().valueEquals("Retry-After", "20")
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.detail").exists();
        assertThat(statuses(1, HttpMethod.PUT, "/api/v1/account", "192.0.2.1")).containsExactly(429);
    }

    @Test
    void eachRouteAndEachClientHasItsOwnAllowance() {
        assertThat(statuses(10, HttpMethod.POST, "/api/v1/auth/login", "192.0.2.1")).contains(429);

        assertThat(statuses(1, HttpMethod.POST, "/api/v1/auth/login", "192.0.2.2")).containsExactly(200);
        assertThat(statuses(1, HttpMethod.POST, "/api/v1/urls", "192.0.2.1")).containsExactly(200);
        assertThat(statuses(1, HttpMethod.GET, "/my-link", "192.0.2.1")).containsExactly(200);
    }

    @Test
    void reportsAreLimitedWithoutLockingAnyoneOut() {
        assertThat(statuses(10, HttpMethod.POST, "/api/v1/reports", "192.0.2.1"))
                .startsWith(200, 200, 200).endsWith(429, 429, 429);
        assertThat(statuses(1, HttpMethod.POST, "/api/v1/auth/login", "192.0.2.1")).containsExactly(200);
    }

    @Test
    void changesAndReadsAreLimitedButTheSiteIsNot() {
        assertThat(statuses(12, HttpMethod.DELETE, "/api/v1/urls/my-link", "192.0.2.1")).endsWith(429);
        assertThat(statuses(40, HttpMethod.GET, "/my-link", "192.0.2.1")).endsWith(429);
        assertThat(statuses(40, HttpMethod.GET, "/app/", "192.0.2.1")).containsOnly(200);
    }

    @Test
    void clientsCannotHideBehindAForgedHeader() {
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            // The trusted proxy adds the real address at the end.
            statuses.addAll(statuses(1, HttpMethod.POST, "/api/v1/auth/login", UUID.randomUUID() + ", 192.0.2.1"));
        }
        assertThat(statuses).endsWith(429, 429);
    }

    @Test
    void oneIpv6NetworkIsOneClient() {
        List<Integer> statuses = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            statuses.addAll(statuses(1, HttpMethod.POST, "/api/v1/auth/login", "2001:db8:0:1::" + i));
        }
        assertThat(statuses).endsWith(429, 429);
        assertThat(statuses(1, HttpMethod.POST, "/api/v1/auth/login", "2001:db8:0:2::1")).containsExactly(200);
    }

    @Test
    void linksKeepWorkingWhileRedisHangs() {
        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            long start = System.nanoTime();
            assertThat(statuses(30, HttpMethod.GET, "/my-link", "192.0.2.1")).containsOnly(200);
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(6));
        } finally {
            REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
    }

    private List<Integer> statuses(int times, HttpMethod method, String path, String forwardedFor) {
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            statuses.add(client.method(method).uri(path).header("X-Forwarded-For", forwardedFor).exchange()
                    .returnResult(Void.class).getStatus().value());
        }
        return statuses;
    }
}
