package com.erez.shortener.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.net.Socket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "management.server.port=0", "spring.data.redis.port=1", "gateway.answer-timeout=500ms",
        "resilience4j.timelimiter.configs.default.timeout-duration=1s",
        "resilience4j.circuitbreaker.configs.default.wait-duration-in-open-state=1s"
})
class CircuitBreakerTest {

    private static final StubService WRITE = new StubService("write-service");
    private static final StubService READ = new StubService("read-service");

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        registry.add("WRITE_SERVICE_URL", WRITE::url);
        registry.add("READ_SERVICE_URL", READ::url);
        registry.add("FRONTEND_URL", READ::url);
    }

    @LocalServerPort private int port;
    @Autowired private WebTestClient client;
    @Autowired private CircuitBreakerRegistry circuitBreakers;

    @BeforeEach
    void closeAll() {
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    @Test
    void leavesAServiceAloneThatDoesNotAnswer() throws Exception {
        WRITE.hang();
        try {
            assertThat(statuses(5, HttpMethod.POST, "/api/v1/urls")).containsOnly(504);

            int requests = WRITE.requests();
            long start = System.nanoTime();
            assertThat(statuses(10, HttpMethod.POST, "/api/v1/auth/login")).containsOnly(503);
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(900));
            assertThat(WRITE.requests()).isEqualTo(requests);
            client.post().uri("/api/v1/urls").exchange()
                    .expectStatus().isEqualTo(503)
                    .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);

            assertThat(statuses(5, HttpMethod.GET, "/my-link")).as("the other service").containsOnly(200);
        } finally {
            WRITE.recover();
        }
        Thread.sleep(1100);
        assertThat(atTheSameTime(10, HttpMethod.POST, "/slow")).as("after the pause").containsOnly(200);
    }

    @Test
    void someFailuresDoNotCutOffEveryone() throws Exception {
        assertThat(statuses(50, HttpMethod.GET, "/my-link")).containsOnly(200);
        assertThat(atTheSameTime(10, HttpMethod.GET, "/hangs")).containsOnly(504);
        assertThat(statuses(5, HttpMethod.GET, "/my-link")).containsOnly(200);
    }

    @Test
    void slowClientsCannotCutOffTheOthers() throws Exception {
        List<Socket> clients = new ArrayList<>();
        try {
            for (int i = 0; i < 10; i++) {
                Socket socket = new Socket("127.0.0.1", port);
                socket.getOutputStream().write(("POST /api/v1/reports HTTP/1.1\r\nHost: localhost\r\n"
                        + "Content-Type: application/json\r\nContent-Length: 100\r\n\r\n{").getBytes());
                clients.add(socket);
            }
            for (Socket socket : clients) {
                socket.setSoTimeout(5000);
                assertThat(new String(socket.getInputStream().readNBytes(12))).isEqualTo("HTTP/1.1 504");
            }
            assertThat(statuses(5, HttpMethod.POST, "/api/v1/reports")).containsOnly(200);
        } finally {
            for (Socket socket : clients) {
                socket.close();
            }
        }
    }

    @Test
    void anErrorIsAnAnswerToo() {
        int requests = READ.requests();
        assertThat(statuses(20, HttpMethod.GET, "/error")).containsOnly(500);
        assertThat(READ.requests()).isEqualTo(requests + 20);
    }

    @Test
    void manyRequestsCanRunAtTheSameTime() throws Exception {
        assertThat(atTheSameTime(100, HttpMethod.GET, "/slow")).containsOnly(200);
    }

    private List<Integer> atTheSameTime(int times, HttpMethod method, String path) throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<List<Integer>>> visitors = new ArrayList<>();
            for (int i = 0; i < times; i++) {
                visitors.add(executor.submit(() -> statuses(1, method, path)));
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<List<Integer>> visitor : visitors) {
                statuses.addAll(visitor.get());
            }
            return statuses;
        }
    }

    private List<Integer> statuses(int times, HttpMethod method, String path) {
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            statuses.add(client.method(method).uri(path).exchange().returnResult(Void.class).getStatus().value());
        }
        return statuses;
    }
}
