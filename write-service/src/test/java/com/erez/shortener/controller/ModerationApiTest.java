package com.erez.shortener.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.erez.shortener.IntegrationTest;
import com.erez.shortener.SafeBrowsingStub;
import com.erez.shortener.model.ModerationStatus;
import com.erez.shortener.security.SecretTokens;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

class ModerationApiTest extends IntegrationTest {

    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping endpoints;

    private String adminKey;

    @BeforeEach
    void appointAdmin() throws Exception {
        adminKey = register();
        jdbc.update("UPDATE users SET admin = true WHERE api_key_hash = ?", SecretTokens.hash(adminKey));
        createAlias("link");
    }

    @Test
    void anyoneCanReportALink() throws Exception {
        assertThat(report(Map.of("code", "link", "reason", "PHISHING", "details", "Asks for\nmy password"))).isEqualTo(204);
        assertThat(report(Map.of("code", "link", "reason", "SPAM"))).isEqualTo(204);
        assertThat(reasons()).containsExactly("PHISHING", "SPAM");
        assertThat(api("POST", "/api/v1/reports", "session=old", Map.of("code", "link", "reason", "SPAM")).statusCode())
                .isEqualTo(204);

        assertThat(report(Map.of("code", "unknown", "reason", "SPAM"))).isEqualTo(404);
        assertThat(report(Map.of("code", "a/b", "reason", "SPAM"))).isEqualTo(400);
        assertThat(report(Map.of("code", "link"))).isEqualTo(400);
        assertThat(report(Map.of("code", "link", "reason", "BORING"))).isEqualTo(400);
        assertThat(report(Map.of("code", "link", "reason", "SPAM", "details", "a\0b"))).isEqualTo(400);
        assertThat(report(Map.of("code", "link", "reason", "SPAM", "details", "x".repeat(501)))).isEqualTo(400);
    }

    @Test
    void reportsPerLinkAreLimitedAndNeverDisableIt() throws Exception {
        inParallel(5, () -> {
            for (int i = 0; i < 12; i++) {
                assertThat(report(Map.of("code", "link", "reason", "SPAM"))).isEqualTo(204);
            }
            return null;
        });
        assertThat(reasons()).hasSizeBetween(50, 54);
        assertThat(cached("link").status()).isEqualTo(ModerationStatus.ACTIVE);
    }

    @Test
    void suspendedLinkStopsAtOnceUntilItIsRestored() throws Exception {
        report(Map.of("code", "link", "reason", "MALWARE"));
        assertThat(admin("PUT", "/urls/link/suspension")).isEqualTo(204);
        assertThat(cached("link").status()).isEqualTo(ModerationStatus.SUSPENDED);
        assertThat(reasons()).as("the report is handled").isEmpty();
        assertThat(report(Map.of("code", "link", "reason", "MALWARE"))).isEqualTo(204);
        assertThat(reasons()).as("nothing left to do").isEmpty();

        assertThat(change("PUT")).as("the owner cannot get around it").isEqualTo(403);
        assertThat(change("DELETE")).isEqualTo(403);
        assertThat(cached("link").status()).isEqualTo(ModerationStatus.SUSPENDED);

        assertThat(admin("DELETE", "/urls/link/suspension")).isEqualTo(204);
        assertThat(cached("link").status()).isEqualTo(ModerationStatus.ACTIVE);
        assertThat(change("DELETE")).isEqualTo(204);
        assertThat(admin("PUT", "/urls/link/suspension")).isEqualTo(404);
    }

    @Test
    void restoringChecksTheWebsiteAgain() throws Exception {
        admin("PUT", "/urls/link/suspension");
        admin("PUT", "/blocked-domains/example.com");
        assertThat(admin("DELETE", "/urls/link/suspension")).as("blocked").isEqualTo(400);
        admin("DELETE", "/blocked-domains/example.com");

        jdbc.update("UPDATE urls SET long_url = ?", SafeBrowsingStub.DANGEROUS);
        assertThat(admin("DELETE", "/urls/link/suspension")).as("became dangerous").isEqualTo(400);
        assertThat(cached("link").status()).isEqualTo(ModerationStatus.SUSPENDED);

        jdbc.update("UPDATE urls SET long_url = ?", SafeBrowsingStub.FAILS);
        assertThat(admin("DELETE", "/urls/link/suspension")).as("no answer").isEqualTo(204);
        assertThat(cached("link").status()).isEqualTo(ModerationStatus.PENDING);
    }

    @Test
    void adminIsToldWhenVisitorsMayNotSeeTheSuspensionYet() throws Exception {
        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            assertThat(admin("PUT", "/urls/link/suspension")).isEqualTo(503);
        } finally {
            REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
        assertThat(admin("PUT", "/urls/link/suspension")).isEqualTo(204);
        assertThat(cached("link").status()).isEqualTo(ModerationStatus.SUSPENDED);
    }

    @Test
    void reportsCanBeDismissed() throws Exception {
        createAlias("other");
        report(Map.of("code", "link", "reason", "SPAM"));
        report(Map.of("code", "other", "reason", "OTHER"));
        assertThat(admin("DELETE", "/urls/link/reports")).isEqualTo(204);
        assertThat(reasons()).containsExactly("OTHER");
        assertThat(cached("link").status()).isEqualTo(ModerationStatus.ACTIVE);
    }

    @Test
    void blockedWebsitesCannotBeShortened() throws Exception {
        assertThat(admin("PUT", "/blocked-domains/Evil.Example.")).isEqualTo(204);
        assertThat(admin("PUT", "/blocked-domains/evil.example")).as("twice").isEqualTo(204);
        create(Map.of("longUrl", "https://evil.example/login"), 400);
        create(Map.of("longUrl", "https://my.EVIL.example.:8443/login"), 400);
        create(Map.of("longUrl", "https://notevil.example/evil.example"), 201);
        assertThat(api("PUT", "/api/v1/urls/link", apiKey, Map.of("longUrl", "http://evil.example")).statusCode())
                .isEqualTo(400);

        assertThat(admin("DELETE", "/blocked-domains/evil.example")).isEqualTo(204);
        create(Map.of("longUrl", "https://evil.example/login"), 201);

        assertThat(admin("PUT", "/blocked-domains/m%C3%BCnchen.example")).isEqualTo(204);
        create(Map.of("longUrl", "https://xn--mnchen-3ya.example"), 400);
        for (String invalid : List.of("com", "not%20a%20website.com", "a..b", "x".repeat(64) + ".com")) {
            assertThat(admin("PUT", "/blocked-domains/" + invalid)).as(invalid).isEqualTo(400);
        }
    }

    /** Finds the endpoints by itself, so that a new one cannot be forgotten. */
    @Test
    void everyAdminEndpointChecksThePermission() throws Exception {
        List<String> checked = new ArrayList<>();
        for (RequestMappingInfo endpoint : endpoints.getHandlerMethods().keySet()) {
            for (String path : endpoint.getPatternValues()) {
                for (RequestMethod method : endpoint.getMethodsCondition().getMethods()) {
                    if (path.startsWith("/api/v1/admin")) {
                        String url = path.replaceAll("\\{\\w+}", "link");
                        assertThat(api(method.name(), url, null, null).statusCode()).as(url).isEqualTo(401);
                        assertThat(api(method.name(), url, apiKey, null).statusCode()).as(url).isEqualTo(403);
                        checked.add(method + " " + path);
                    }
                }
            }
        }
        assertThat(checked).isNotEmpty();
    }

    @Test
    void aFormerAdministratorIsRefusedAtOnce() throws Exception {
        assertThat(admin("DELETE", "/urls/link/reports")).isEqualTo(204);
        jdbc.update("UPDATE users SET admin = false");
        assertThat(admin("DELETE", "/urls/link/reports")).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/v1/admin/urls/link/suspension", "//api/v1/admin/urls/link/suspension",
            "/api/v1/admin;x=1/urls/link/suspension", "/api/v1/%61dmin/urls/link/suspension",
            "/api/v1/admin/urls/link/suspension/", "/api/v1/ADMIN/urls/link/suspension"
    })
    void onlyAdministratorsAreLetIn(String path) throws Exception {
        assertThat(api("PUT", path, null, null).statusCode()).isIn(400, 401, 404);
        assertThat(api("PUT", path, apiKey, null).statusCode()).isIn(400, 403, 404);
        assertThat(cached("link").status()).isEqualTo(ModerationStatus.ACTIVE);
    }

    private int report(Map<String, ?> report) throws Exception {
        return api("POST", "/api/v1/reports", null, report).statusCode();
    }

    private int admin(String method, String path) throws Exception {
        return api(method, "/api/v1/admin" + path, adminKey, null).statusCode();
    }

    private int change(String method) throws Exception {
        return api(method, "/api/v1/urls/link", apiKey, method.equals("PUT") ? Map.of("longUrl", TARGET) : null)
                .statusCode();
    }

    private List<String> reasons() {
        return jdbc.queryForList("SELECT reason FROM abuse_reports ORDER BY id", String.class);
    }
}
