package com.erez.shortener.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.security.SecretTokens;
import org.junit.jupiter.api.Test;

class AccountReadApiTest extends IntegrationTest {

    @Test
    void sessionCookieWorksUntilItExpires() throws Exception {
        addUrl("mine");
        addSession("valid", "1 hour");
        addSession("expired", "-1 second");

        assertThat(send("GET", "/api/v1/urls/mine", "Cookie", "session=valid").statusCode()).isEqualTo(200);
        assertThat(body(send("GET", "/api/v1/account", "Cookie", "session=valid")).get("name").asText())
                .isEqualTo("Test");
        assertThat(send("GET", "/api/v1/account", "Cookie", "session=expired").statusCode()).isEqualTo(401);
        assertThat(send("GET", "/api/v1/account", "Cookie", "session=wrong").statusCode()).isEqualTo(401);
        assertThat(send("GET", "/api/v1/account").statusCode()).isEqualTo(401);
    }

    private void addSession(String token, String lifetime) {
        jdbc.update("INSERT INTO sessions VALUES (?, ?, now() + ?::interval)",
                SecretTokens.hash(token), userId, lifetime);
    }
}
