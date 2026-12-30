package com.erez.shortener;

import com.erez.shortener.cache.RedirectCache;
import com.erez.shortener.security.SecretTokens;
import com.erez.shortener.service.DomainBlacklist;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.lifecycle.Startables;

/** Runs read-service against real PostgreSQL and Redis containers, shared by all test classes. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "management.server.port=0",
        "shortener.base-url=https://sho.rt",
        // Lenient, so that a busy build machine does not cause false failures.
        "shortener.redis-command-timeout=500ms",
        "spring.datasource.hikari.data-source-properties.socketTimeout=1",
        // Tests save the clicks themselves.
        "shortener.analytics.flush-interval=1h",
        "shortener.blacklist-refresh-interval=1h"
})
public abstract class IntegrationTest {

    @ServiceConnection
    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @ServiceConnection(name = "redis")
    protected static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static {
        Startables.deepStart(POSTGRES, REDIS).join();
    }

    protected static final String TARGET = "https://example.com/some/long/path?q=1";
    protected static final String API_KEY = "test-key";

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired protected RedirectCache cache;
    @Autowired protected DomainBlacklist blacklist;
    @Autowired protected StringRedisTemplate redis;
    @Autowired protected JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();
    protected long userId;

    @BeforeEach
    void startClean() {
        jdbc.execute("TRUNCATE users, sessions, urls, click_stats, abuse_reports, blocked_domains");
        blacklist.refresh();
        Set<String> cached = redis.keys("shortener:url:*");
        if (!cached.isEmpty()) {
            redis.delete(cached);
        }
        cache.checkRedis();
        userId = addUser(API_KEY);
    }

    protected long addUser(String apiKey) {
        return jdbc.queryForObject("INSERT INTO users (name, api_key_hash) VALUES ('Test', ?) RETURNING id",
                Long.class, SecretTokens.hash(apiKey));
    }

    /** Stores a URL the way write-service does, but without caching it. Returns its id. */
    protected long addUrl(String code) {
        return jdbc.queryForObject("INSERT INTO urls (code, long_url, user_id) VALUES (?, ?, ?) RETURNING id",
                Long.class, code, TARGET, userId);
    }

    protected HttpResponse<String> visit(String code, String... headers) throws Exception {
        return send("GET", "/" + code, headers);
    }

    protected HttpResponse<String> get(String path) throws Exception {
        return send("GET", path, "X-API-Key", API_KEY);
    }

    protected HttpResponse<String> send(String method, String path, String... headers) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (headers.length > 0) {
            request.headers(headers);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    protected JsonNode body(HttpResponse<String> response) throws Exception {
        return json.readTree(response.body());
    }
}
