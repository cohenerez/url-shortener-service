package com.erez.shortener.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

class AdminReadApiTest extends IntegrationTest {

    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping endpoints;

    @BeforeEach
    void appointAdmin() {
        jdbc.update("UPDATE users SET admin = true");
    }

    @Test
    void showsReportedLinksMostReportedFirst() throws Exception {
        long once = addUrl("once");
        long twice = addUrl("twice");
        long blocked = addUrl("blocked");
        jdbc.update("UPDATE urls SET long_url = 'https://www.evil.example/' WHERE id = ?", blocked);
        jdbc.update("INSERT INTO blocked_domains VALUES ('evil.example')");
        addReport(twice, "PHISHING", "first");
        addReport(twice, "SPAM", null);
        addReport(once, "OTHER", null);
        addReport(blocked, "MALWARE", null);

        JsonNode reported = body(get("/api/v1/admin/reports"));
        assertThat(reported.findValuesAsText("code")).containsExactly("twice", "once");
        assertThat(reported.get(0).get("url").get("longUrl").asText()).isEqualTo(TARGET);
        assertThat(reported.get(0).get("reports").findValuesAsText("reason")).containsExactly("SPAM", "PHISHING");
        assertThat(reported.get(0).get("reports").get(1).get("details").asText()).isEqualTo("first");
        assertThat(reported.get(0).get("reports").get(1).get("createdAt").asText()).startsWith("20");
    }

    @Test
    void showsSuspendedLinksAndBlockedWebsites() throws Exception {
        addUrl("fine");
        addUrl("bad");
        jdbc.update("UPDATE urls SET status = 'SUSPENDED', suspended_at = now() WHERE code = 'bad'");
        jdbc.update("INSERT INTO blocked_domains VALUES ('b.example'), ('a.example')");

        JsonNode suspended = body(get("/api/v1/admin/suspended-urls"));
        assertThat(suspended.findValuesAsText("code")).containsExactly("bad");
        assertThat(suspended.get(0).get("suspended").asBoolean()).isTrue();
        assertThat(get("/api/v1/admin/blocked-domains").body()).isEqualTo("[\"a.example\",\"b.example\"]");
    }

    /** Finds the endpoints by itself, so that a new one cannot be forgotten. */
    @Test
    void everyAdminEndpointChecksThePermission() throws Exception {
        addUser("other-key");
        assertThat(body(get("/api/v1/account")).get("admin").asBoolean()).isTrue();
        assertThat(body(send("GET", "/api/v1/account", "X-API-Key", "other-key")).get("admin").asBoolean()).isFalse();

        List<String> checked = new ArrayList<>();
        for (RequestMappingInfo endpoint : endpoints.getHandlerMethods().keySet()) {
            for (String path : endpoint.getPatternValues()) {
                for (RequestMethod method : endpoint.getMethodsCondition().getMethods()) {
                    if (path.startsWith("/api/v1/admin")) {
                        String url = path.replaceAll("\\{\\w+}", "link");
                        assertThat(send(method.name(), url).statusCode()).as(url).isEqualTo(401);
                        assertThat(send(method.name(), url, "X-API-Key", "other-key").statusCode())
                                .as(url).isEqualTo(403);
                        checked.add(method + " " + path);
                    }
                }
            }
        }
        assertThat(checked).isNotEmpty();
    }

    private void addReport(long urlId, String reason, String details) {
        jdbc.update("INSERT INTO abuse_reports (url_id, reason, details) VALUES (?, ?, ?)", urlId, reason, details);
    }
}
