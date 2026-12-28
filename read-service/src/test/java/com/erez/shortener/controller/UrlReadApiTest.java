package com.erez.shortener.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

class UrlReadApiTest extends IntegrationTest {

    @Test
    void showsOneUrl() throws Exception {
        addUrl("mine");
        JsonNode url = body(get("/api/v1/urls/mine"));

        assertThat(url.get("shortUrl").asText()).isEqualTo("https://sho.rt/mine");
        assertThat(url.get("longUrl").asText()).isEqualTo(TARGET);
        assertThat(url.get("expiresAt").isNull()).isTrue();
        assertThat(get("/api/v1/urls/other").statusCode()).isEqualTo(404);
    }

    @Test
    void listIsPaged() throws Exception {
        addUrl("item1");
        addUrl("item2");
        addUrl("item3");

        JsonNode first = body(get("/api/v1/urls?limit=2"));
        assertThat(first.get("items").findValuesAsText("code")).containsExactly("item3", "item2");

        JsonNode second = body(get("/api/v1/urls?limit=2&before=" + first.get("nextBefore")));
        assertThat(second.get("items").findValuesAsText("code")).containsExactly("item1");
        assertThat(second.get("nextBefore").isNull()).isTrue();

        assertThat(get("/api/v1/urls?limit=0").statusCode()).isEqualTo(400);
    }

    @Test
    void onlyTheOwnerSeesAUrl() throws Exception {
        addUrl("private");
        addUser("other-key");

        for (String path : new String[] {"/api/v1/urls/private", "/api/v1/urls/private/analytics"}) {
            assertThat(send("GET", path).statusCode()).as(path).isEqualTo(401);
            assertThat(send("GET", path, "X-API-Key", "wrong").statusCode()).as(path).isEqualTo(401);
            assertThat(send("GET", path, "X-API-Key", "other-key").statusCode()).as(path).isEqualTo(404);
        }
        assertThat(body(send("GET", "/api/v1/urls", "X-API-Key", "other-key")).get("items")).isEmpty();
    }
}
