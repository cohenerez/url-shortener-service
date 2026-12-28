package com.erez.shortener.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.scheduler.ExpiredSessionCleanup;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AccountApiTest extends IntegrationTest {

    private static final String PASSWORD = "correct horse";

    @Autowired private ExpiredSessionCleanup cleanup;

    @Test
    void signUpLogsIn() throws Exception {
        HttpResponse<String> response = signUp("Dana@Example.com");
        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(body(response).get("email").asText()).isEqualTo("dana@example.com");
        assertThat(response.body()).doesNotContainIgnoringCase("password");
        assertThat(response.headers().firstValue("Set-Cookie").orElseThrow())
                .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api");

        assertThat(createLink(session(response))).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT password_hash FROM users WHERE email IS NOT NULL", String.class))
                .startsWith("$2");
    }

    @Test
    void logInNeedsTheRightPassword() throws Exception {
        signUp("dana@example.com");
        assertThat(createLink(session(logIn("DANA@example.com", PASSWORD)))).isEqualTo(201);
        assertThat(logIn("dana@example.com", "wrong password").statusCode()).isEqualTo(401);
        assertThat(logIn("dana@example.com", "x".repeat(100)).statusCode()).isEqualTo(401);
        assertThat(logIn("nobody@example.com", PASSWORD).statusCode()).isEqualTo(401);
        assertThat(logIn("nobody@example.com", "unknown").statusCode()).isEqualTo(401);
    }

    @Test
    void logOutEndsTheSession() throws Exception {
        String session = session(signUp("dana@example.com"));
        HttpResponse<String> response = api("POST", "/api/v1/auth/logout", session, null);
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.headers().firstValue("Set-Cookie").orElseThrow()).contains("Max-Age=0");
        assertThat(createLink(session)).isEqualTo(401);
        assertThat(api("POST", "/api/v1/auth/logout", session, null).statusCode()).isEqualTo(204);
    }

    @Test
    void emailIsUniqueEvenUnderConcurrency() throws Exception {
        List<Integer> statuses = inParallel(8, () -> signUp("popular@example.com").statusCode());
        assertThat(statuses).filteredOn(status -> status == 201).hasSize(1);
        assertThat(statuses).filteredOn(status -> status == 409).hasSize(7);
    }

    @Test
    void rejectsInvalidSignUps() throws Exception {
        assertThat(signUp("not-an-email").statusCode()).isEqualTo(400);
        for (String password : new String[] {"short", "x".repeat(73), "\u05d0".repeat(37)}) {
            assertThat(api("POST", "/api/v1/auth/signup", null,
                    Map.of("name", "Dana", "email", "dana@example.com", "password", password)).statusCode())
                    .isEqualTo(400);
        }
    }

    @Test
    void changingTheEmailNeedsThePassword() throws Exception {
        signUp("taken@example.com");
        String session = session(signUp("dana@example.com"));

        assertThat(update(session, Map.of("name", "Dana L", "email", "dana@example.com"))).isEqualTo(200);
        assertThat(update(session, Map.of("name", "Dana", "email", "new@example.com"))).isEqualTo(403);
        assertThat(update(session, Map.of("name", "Dana", "email", "new@example.com",
                "currentPassword", "wrong password"))).isEqualTo(403);
        assertThat(update(session, Map.of("name", "Dana", "email", "taken@example.com",
                "currentPassword", PASSWORD))).isEqualTo(409);
        assertThat(update(session, Map.of("name", "Dana", "email", "new@example.com",
                "currentPassword", PASSWORD))).isEqualTo(200);

        assertThat(logIn("new@example.com", PASSWORD).statusCode()).isEqualTo(200);
        assertThat(logIn("dana@example.com", PASSWORD).statusCode()).isEqualTo(401);
        assertThat(update(apiKey, Map.of("name", "Api", "email", "api@example.com"))).isEqualTo(403);
    }

    @Test
    void cleanupDeletesOnlyExpiredSessions() throws Exception {
        String session = session(signUp("dana@example.com"));
        signUp("other@example.com");
        jdbc.update("UPDATE sessions SET expires_at = now() - interval '1 second' "
                + "WHERE user_id = (SELECT id FROM users WHERE email = 'other@example.com')");
        cleanup.run();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sessions", Long.class)).isEqualTo(1);
        assertThat(createLink(session)).isEqualTo(201);
    }

    private HttpResponse<String> signUp(String email) throws Exception {
        return api("POST", "/api/v1/auth/signup", null,
                Map.of("name", "Dana", "email", email, "password", PASSWORD));
    }

    private HttpResponse<String> logIn(String email, String password) throws Exception {
        return api("POST", "/api/v1/auth/login", null, Map.of("email", email, "password", password));
    }

    private int update(String key, Map<String, String> profile) throws Exception {
        return api("PUT", "/api/v1/account", key, profile).statusCode();
    }

    private int createLink(String key) throws Exception {
        return api("POST", "/api/v1/urls", key, Map.of("longUrl", TARGET)).statusCode();
    }

    private static String session(HttpResponse<String> response) {
        return response.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
    }
}
