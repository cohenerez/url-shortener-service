package com.erez.shortener.gateway;

import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/** There is no Redis here, which also shows that the gateway works without it. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "management.server.port=0", "spring.data.redis.port=1"
})
class RoutingTest {

    private static final StubService WRITE = new StubService("write-service");
    private static final StubService FRONTEND = new StubService("frontend");
    private static final StubService READ = new StubService("read-service");

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        registry.add("WRITE_SERVICE_URL", WRITE::url);
        registry.add("FRONTEND_URL", FRONTEND::url);
        registry.add("READ_SERVICE_URL", READ::url);
    }

    @Autowired private WebTestClient client;

    @ParameterizedTest
    @CsvSource({
            "POST, write-service", "PUT, write-service", "DELETE, write-service",
            "GET, read-service", "HEAD, read-service"
    })
    void sendsChangesToTheWriteServiceAndTheRestToTheReadService(String method, String service) {
        for (String path : new String[] {"/my-link", "/api/v1/urls", "/api/v1/urls/my-link"}) {
            client.method(HttpMethod.valueOf(method)).uri(path).exchange()
                    .expectStatus().isOk()
                    .expectHeader().valueEquals("X-Service", service);
        }
    }

    @ParameterizedTest
    @CsvSource({"/, frontend", "/app, frontend", "/app/links/my-link, frontend", "/apple, read-service"})
    void servesTheSiteUnderApp(String path, String service) {
        client.get().uri(path).exchange().expectHeader().valueEquals("X-Service", service);
    }

    /** The services would accept these, so they would get around the rate limit for logins. */
    @ParameterizedTest
    @ValueSource(strings = {"//api/v1/auth/login", "/api//v1/auth/login", "/;/api/v1/auth/login", "/api/v1/auth/login//"})
    void refusesEmptyPathSegments(String path) {
        client.post().uri(uri -> URI.create(uri.build() + path)).exchange().expectStatus().isBadRequest();
    }

    @Test
    void passesRedirectsOnToTheVisitor() {
        client.get().uri("/moved").exchange()
                .expectStatus().isFound()
                .expectHeader().valueEquals("Location", "https://example.com/target?a=b%7Cc")
                .expectHeader().valueEquals("Cache-Control", "no-store");
    }

    @Test
    void forwardsTheWholeRequest() {
        client.post().uri("/api/v1/urls?a={value}", "b c")
                .header("X-API-Key", "secret")
                .header("Referer", "https://news.example.com/")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"longUrl\":\"https://example.com\"}")
                .exchange()
                .expectHeader().valueEquals("X-Received",
                        "/api/v1/urls?a=b%20c key=secret referer=https://news.example.com/")
                .expectBody().json("{\"longUrl\":\"https://example.com\"}");
    }

    @Test
    void redirectsKeepWorkingWhileTheWriteServiceIsDown() {
        WRITE.stop();
        try {
            client.post().uri("/api/v1/urls").exchange()
                    .expectStatus().isEqualTo(503)
                    .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);
            client.get().uri("/moved").exchange().expectStatus().isFound();
        } finally {
            WRITE.start();
        }
    }
}
