package com.erez.shortener;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.cache.RedirectCache;
import com.erez.shortener.model.RedirectTarget;
import com.erez.shortener.service.DomainBlacklist;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.lifecycle.Startables;

/** Runs write-service against real PostgreSQL and Redis containers, shared by all test classes. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "management.server.port=0",
        "shortener.base-url=https://sho.rt",
        "shortener.counter.block-size=10",
        // Lenient, so that a busy build machine does not cause false failures.
        "shortener.redis-command-timeout=500ms",
        // Tests run the cleanup themselves, in small batches.
        "shortener.cleanup.cron=-",
        "shortener.cleanup.batch-size=2",
        "shortener.blacklist-refresh-interval=1h",
        "shortener.safe-browsing.api-key=test-key",
        "shortener.safe-browsing.retry-interval=1h",
        "resilience4j.timelimiter.instances.google.timeout-duration=1s",
        "resilience4j.circuitbreaker.instances.google.wait-duration-in-open-state=1s"
})
public abstract class IntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @ServiceConnection(name = "redis")
    protected static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    protected static final SafeBrowsingStub GOOGLE = new SafeBrowsingStub();

    static {
        Startables.deepStart(POSTGRES, REDIS).join();
    }

    @DynamicPropertySource
    static void google(DynamicPropertyRegistry registry) {
        registry.add("shortener.safe-browsing.url", GOOGLE::url);
    }

    protected static final String TARGET = "https://example.com/some/long/path?q=1";

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired protected RedirectCache cache;
    @Autowired private DomainBlacklist blacklist;
    @Autowired protected StringRedisTemplate redis;
    @Autowired protected JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();
    protected String apiKey;

    @BeforeEach
    void startClean() throws Exception {
        jdbc.execute("TRUNCATE users, sessions, urls, click_stats, abuse_reports, blocked_domains");
        blacklist.refresh();
        Set<String> cached = redis.keys("shortener:[us]*");
        if (!cached.isEmpty()) {
            redis.delete(cached);
        }
        cache.checkRedis();
        apiKey = register();
    }

    protected String register() throws Exception {
        return body(api("POST", "/api/v1/users", null, Map.of("name", "Test"))).get("apiKey").asText();
    }

    protected JsonNode create(Map<String, ?> request, int expectedStatus) throws Exception {
        HttpResponse<String> response = api("POST", "/api/v1/urls", apiKey, request);
        assertThat(response.statusCode()).as("%s -> %s", request, response.body()).isEqualTo(expectedStatus);
        return body(response);
    }

    protected String createGenerated() throws Exception {
        return create(Map.of("longUrl", TARGET), 201).get("code").asText();
    }

    protected void createAlias(String alias) throws Exception {
        create(Map.of("longUrl", TARGET, "customAlias", alias), 201);
    }

    protected RedirectTarget cached(String code) {
        return cache.get(code, missing -> {
            throw new AssertionError(missing + " is not cached");
        });
    }

    /** Adds one click to every URL, as read-service does. */
    protected void addClicks() {
        jdbc.update("INSERT INTO click_stats SELECT id, current_date, 'direct', 1 FROM urls");
    }

    /** The codes of all URLs that have statistics, plus null for statistics without a URL. */
    protected List<String> codesWithClicks() {
        return jdbc.queryForList(
                "SELECT code FROM click_stats LEFT JOIN urls ON id = url_id ORDER BY code", String.class);
    }

    /** The key is an API key, a "session=..." cookie, or null. */
    protected HttpResponse<String> api(String method, String path, String key, Map<String, ?> body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (key != null) {
            request.header(key.startsWith("session=") ? "Cookie" : "X-API-Key", key);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    protected JsonNode body(HttpResponse<String> response) throws Exception {
        return json.readTree(response.body());
    }

    protected static <T> List<T> inParallel(int times, Callable<T> task) throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<T> results = new ArrayList<>();
            for (var future : executor.invokeAll(IntStream.range(0, times).mapToObj(i -> task).toList())) {
                results.add(future.get());
            }
            return results;
        }
    }
}
