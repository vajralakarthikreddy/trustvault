package com.trustvault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.trustvault.access.AccessGrant;
import com.trustvault.access.GrantStatus;
import com.trustvault.support.Persona;
import com.trustvault.support.VaultTestBase;
import com.trustvault.vault.DocumentStatus;
import com.trustvault.vault.VaultDocument;

/**
 * G1 + G4 as one sweep: an ordinary user hits EVERY route that takes a document id.
 *
 * The first test makes the sweep self-maintaining: if anyone adds a new route with
 * {docId} and forgets to add it to the table below, the build fails.
 */
class StrangerSweepTest extends VaultTestBase {

    /** body: JSON body, or "form" to send email+level as form fields, or null. */
    record Route(HttpMethod method, String pattern, String body, int viewOnlyStatus) {
    }

    static final List<Route> ROUTES = List.of(
            new Route(HttpMethod.GET, "/d/{docId}", null, 200),
            new Route(HttpMethod.GET, "/d/{docId}/download", null, 403),
            new Route(HttpMethod.GET, "/d/{docId}/manage", null, 403),
            new Route(HttpMethod.POST, "/d/{docId}/share", "form", 403),
            new Route(HttpMethod.POST, "/d/{docId}/grants/{userId}/revoke", null, 403),
            new Route(HttpMethod.POST, "/d/{docId}/delete", null, 403),
            new Route(HttpMethod.GET, "/api/documents/{docId}", null, 200),
            new Route(HttpMethod.GET, "/api/documents/{docId}/download", null, 403),
            new Route(HttpMethod.DELETE, "/api/documents/{docId}", null, 403),
            new Route(HttpMethod.GET, "/api/documents/{docId}/grants", null, 403),
            new Route(HttpMethod.POST, "/api/documents/{docId}/grants", "json", 403),
            new Route(HttpMethod.DELETE, "/api/documents/{docId}/grants/{userId}", null, 403),
            new Route(HttpMethod.GET, "/api/documents/{docId}/events", null, 403));

    private Persona alice;
    private Persona bob;
    private Persona mallory;
    private String doc;

    @BeforeEach
    void setUp() throws Exception {
        alice = persona("Alice");
        bob = persona("Bob");
        mallory = persona("Mallory");
        doc = uploadText(alice, "sweep-target.txt", "SWEEP-SECRET-0042");
        share(alice, doc, bob, "VIEW");
    }

    @Test
    void everyRouteThatTakesADocumentIdIsInTheSweepTable() {
        RequestMappingHandlerMapping mapping =
                context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
        Set<String> mapped = new TreeSet<>();
        mapping.getHandlerMethods().forEach((info, handler) -> {
            for (String pattern : info.getPatternValues()) {
                if (!pattern.contains("{docId}")) {
                    continue;
                }
                Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
                assertThat(methods).as("%s must declare its HTTP method", pattern).isNotEmpty();
                for (RequestMethod method : methods) {
                    mapped.add(method.name() + " " + pattern);
                }
            }
        });
        Set<String> table = ROUTES.stream()
                .map(r -> r.method().name() + " " + r.pattern())
                .collect(Collectors.toCollection(TreeSet::new));
        assertThat(mapped).isEqualTo(table);
    }

    @Test
    void aStrangerIsRefusedWith404OnEveryDocumentRoute() throws Exception {
        long deniedBefore = events("ACCESS_DENIED", doc);
        for (Route route : ROUTES) {
            MvcResult result = mvc.perform(request(route, mallory, doc)).andReturn();
            assertThat(result.getResponse().getStatus()).as("%s %s", route.method(), route.pattern()).isEqualTo(404);
            assertThat(body(result)).as("%s %s", route.method(), route.pattern())
                    .doesNotContain("SWEEP-SECRET-0042")
                    .doesNotContain("sweep-target.txt");
        }
        // nothing changed
        assertThat(mongo.findById(doc, VaultDocument.class).status()).isEqualTo(DocumentStatus.ACTIVE);
        assertThat(mongo.findAll(AccessGrant.class)).singleElement()
                .satisfies(g -> assertThat(g.status()).isEqualTo(GrantStatus.ACTIVE));
        // and every single attempt was recorded exactly once
        assertThat(events("ACCESS_DENIED", doc)).isEqualTo(deniedBefore + ROUTES.size());
    }

    @Test
    void aViewOnlyGranteeGetsExactlyWhatViewAllowsAndNothingMore() throws Exception {
        for (Route route : ROUTES) {
            MvcResult result = mvc.perform(request(route, bob, doc)).andReturn();
            assertThat(result.getResponse().getStatus()).as("%s %s", route.method(), route.pattern())
                    .isEqualTo(route.viewOnlyStatus());
        }
        assertThat(mongo.findById(doc, VaultDocument.class).status()).isEqualTo(DocumentStatus.ACTIVE);
    }

    private MockHttpServletRequestBuilder request(Route route, Persona who, String documentId) {
        String uri = route.pattern().replace("{docId}", documentId).replace("{userId}", bob.id());
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(route.method(), uri)
                .session(who.session());
        if (route.method() != HttpMethod.GET) {
            request = request.with(csrf());
        }
        if ("json".equals(route.body())) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(shareJson(who.email(), "DOWNLOAD"));
        }
        if ("form".equals(route.body())) {
            for (Map.Entry<String, String> field : Map.of("email", who.email(), "level", "DOWNLOAD").entrySet()) {
                request = request.param(field.getKey(), field.getValue());
            }
        }
        return request;
    }
}
