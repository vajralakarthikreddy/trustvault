package com.trustvault;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.jayway.jsonpath.JsonPath;

/**
 * Black-box attack run against a DEPLOYED TrustVault, over real HTTPS, exactly the way the
 * assessors test: sign in as ordinary users and try to reach what was never shared.
 *
 * Skipped unless a target is given. Only ever point this at YOUR OWN deployment:
 *   ./mvnw test -Dtest=LiveAttackSuiteTest -Dtv.target=https://your-app.onrender.com
 */
class LiveAttackSuiteTest {

    private static final String TARGET = target();

    @BeforeAll
    static void onlyWhenATargetIsGiven() {
        Assumptions.assumeTrue(TARGET != null, "set -Dtv.target=https://your-deployment to run the live suite");
    }

    @Test
    void attackTheDeployedSystem() throws Exception {
        String secret = "LIVE-SECRET-" + UUID.randomUUID();
        Client alice = Client.signUp("alice");
        Client bob = Client.signUp("bob");
        Client mallory = Client.signUp("mallory");

        String doc = alice.uploadText("live-check.txt", secret);
        List<String> contentRoutes = List.of("/d/" + doc, "/d/" + doc + "/download", "/api/documents/" + doc,
                "/api/documents/" + doc + "/download");

        // G1: a stranger reaches nothing, by any route
        for (String path : List.of("/d/" + doc, "/d/" + doc + "/download", "/d/" + doc + "/manage",
                "/api/documents/" + doc, "/api/documents/" + doc + "/download", "/api/documents/" + doc + "/grants",
                "/api/documents/" + doc + "/events")) {
            HttpResponse<String> r = mallory.get(path);
            assertThat(r.statusCode()).as("mallory GET " + path).isEqualTo(404);
            assertThat(r.body()).doesNotContain(secret);
        }

        // G4: a stranger cannot share, revoke or delete
        assertThat(mallory.postJson("/api/documents/" + doc + "/grants", share(mallory.email, "DOWNLOAD")).statusCode())
                .isEqualTo(404);
        assertThat(mallory.delete("/api/documents/" + doc).statusCode()).isEqualTo(404);

        // G3: VIEW can view but cannot download or re-share
        assertThat(alice.postJson("/api/documents/" + doc + "/grants", share(bob.email, "VIEW")).statusCode())
                .isEqualTo(201);
        assertThat(bob.get("/api/documents/" + doc).statusCode()).isEqualTo(200);
        assertThat(bob.get("/api/documents/" + doc + "/download").statusCode()).isEqualTo(403);
        assertThat(bob.get("/d/" + doc + "/download").statusCode()).isEqualTo(403);
        assertThat(bob.postJson("/api/documents/" + doc + "/grants", share(mallory.email, "VIEW")).statusCode())
                .isEqualTo(403);

        // upgrade to DOWNLOAD
        assertThat(alice.postJson("/api/documents/" + doc + "/grants", share(bob.email, "DOWNLOAD")).statusCode())
                .isEqualTo(200);
        HttpResponse<String> download = bob.get("/api/documents/" + doc + "/download");
        assertThat(download.statusCode()).isEqualTo(200);
        assertThat(download.body()).isEqualTo(secret);

        // G4: grant IDOR, mallory names bob's grant on alice's document
        assertThat(mallory.delete("/api/documents/" + doc + "/grants/" + bob.id).statusCode()).isEqualTo(404);
        assertThat(bob.get("/api/documents/" + doc).statusCode()).isEqualTo(200);

        // G2: revoke, then bob's SAME session is refused on every route immediately
        assertThat(alice.delete("/api/documents/" + doc + "/grants/" + bob.id).statusCode()).isEqualTo(204);
        for (String path : contentRoutes) {
            HttpResponse<String> r = bob.get(path);
            assertThat(r.statusCode()).as("bob after revoke GET " + path).isEqualTo(404);
            assertThat(r.body()).doesNotContain(secret);
        }

        // G5: the owner's trail shows each action exactly once
        String trail = alice.get("/api/documents/" + doc + "/events").body();
        assertThat(count(trail, "UPLOAD")).isEqualTo(1);
        assertThat(count(trail, "SHARE")).isEqualTo(1);
        assertThat(count(trail, "SHARE_UPDATED")).isEqualTo(1);
        assertThat(count(trail, "REVOKE")).isEqualTo(1);
        assertThat(count(trail, "DOWNLOAD")).isEqualTo(1);
        assertThat(count(trail, "VIEW")).isEqualTo(2);
        assertThat(count(trail, "ACCESS_DENIED")).isGreaterThanOrEqualTo(13);
        // and none of it can be deleted
        assertThat(alice.delete("/api/documents/" + doc + "/events").statusCode()).isEqualTo(405);
    }

    private static int count(String trailJson, String action) {
        List<Object> matches = JsonPath.read(trailJson, "$.items[?(@.action == '" + action + "')]");
        return matches.size();
    }

    private static String share(String email, String level) {
        return "{\"email\":\"" + email + "\",\"level\":\"" + level + "\"}";
    }

    private static String target() {
        String value = System.getProperty("tv.target");
        if (value == null || value.isBlank() || value.startsWith("${")) {
            return null;
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    /** One browser-like user: its own cookie jar (session) and CSRF token. */
    private static final class Client {

        final HttpClient http;
        final String email;
        String id;
        String csrfHeader = "X-CSRF-TOKEN";
        String csrfToken;

        private Client(String email) {
            CookieManager cookies = new CookieManager();
            cookies.setCookiePolicy(CookiePolicy.ACCEPT_ALL);
            this.http = HttpClient.newBuilder()
                    .cookieHandler(cookies)
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .connectTimeout(Duration.ofSeconds(60))
                    .build();
            this.email = email;
        }

        static Client signUp(String name) throws Exception {
            Client c = new Client(name + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test");
            String password = "Live-Test-Password-" + UUID.randomUUID().toString().substring(0, 6);
            c.refreshCsrf();
            HttpResponse<String> signup = c.postForm("/signup", Map.of("displayName", name, "email", c.email,
                    "password", password, "confirmPassword", password));
            assertThat(signup.statusCode()).as("signup").isEqualTo(302);
            c.refreshCsrf();
            HttpResponse<String> login = c.postForm("/login", Map.of("email", c.email, "password", password));
            assertThat(login.headers().firstValue("Location").orElse("")).as("login").endsWith("/dashboard");
            c.refreshCsrf(); // the token changes at login
            c.id = JsonPath.read(c.get("/api/me").body(), "$.id");
            return c;
        }

        void refreshCsrf() throws Exception {
            String json = get("/api/csrf").body();
            csrfHeader = JsonPath.read(json, "$.headerName");
            csrfToken = JsonPath.read(json, "$.token");
        }

        HttpResponse<String> get(String path) throws Exception {
            return http.send(HttpRequest.newBuilder(URI.create(TARGET + path)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> delete(String path) throws Exception {
            return http.send(HttpRequest.newBuilder(URI.create(TARGET + path)).header(csrfHeader, csrfToken)
                    .DELETE().build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> postJson(String path, String json) throws Exception {
            return http.send(HttpRequest.newBuilder(URI.create(TARGET + path))
                    .header(csrfHeader, csrfToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> postForm(String path, Map<String, String> fields) throws Exception {
            String form = fields.entrySet().stream()
                    .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                    .collect(Collectors.joining("&")) + "&_csrf=" + enc(csrfToken);
            return http.send(HttpRequest.newBuilder(URI.create(TARGET + path))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
        }

        String uploadText(String fileName, String content) throws Exception {
            String boundary = "----trustvault" + UUID.randomUUID();
            String body = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n"
                    + "Content-Type: text/plain\r\n\r\n"
                    + content + "\r\n"
                    + "--" + boundary + "--\r\n";
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(TARGET + "/api/documents"))
                    .header(csrfHeader, csrfToken)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(r.statusCode()).as("upload").isEqualTo(201);
            return JsonPath.read(r.body(), "$.id");
        }

        private static String enc(String value) {
            return URLEncoder.encode(value, StandardCharsets.UTF_8);
        }
    }
}
