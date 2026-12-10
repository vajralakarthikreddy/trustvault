package com.trustvault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import com.trustvault.access.AccessGrant;
import com.trustvault.access.GrantStatus;
import com.trustvault.support.Persona;
import com.trustvault.support.VaultTestBase;

/** G2: once the owner revokes, every path is refused for that user on the very next request. */
class G2RevocationTest extends VaultTestBase {

    private static final String SECRET = "Board minutes: TOPSECRET-G2-4410";

    private Persona alice;
    private Persona bob;
    private String doc;
    private List<String> contentRoutes;

    @BeforeEach
    void setUp() throws Exception {
        alice = persona("Alice");
        bob = persona("Bob");
        doc = uploadText(alice, "minutes.txt", SECRET);
        share(alice, doc, bob, "DOWNLOAD");
        contentRoutes = List.of("/d/" + doc, "/d/" + doc + "/download", "/api/documents/" + doc,
                "/api/documents/" + doc + "/download");
    }

    @Test
    void T04_T05_revokeTakesEffectOnTheNextRequestInTheSameOpenSession() throws Exception {
        for (String route : contentRoutes) {
            mvc.perform(as(bob, get(route))).andExpect(status().isOk());
        }

        revoke(alice, doc, bob);

        // Same session, same links/ids that worked a moment ago, no re-login, no waiting:
        for (String route : contentRoutes) {
            MvcResult result = mvc.perform(as(bob, get(route))).andReturn();
            assertThat(result.getResponse().getStatus()).as(route).isEqualTo(404);
            assertThat(body(result)).as(route).doesNotContain(SECRET);
        }
    }

    @Test
    void revokingThroughTheUiFormIsJustAsImmediate() throws Exception {
        mvc.perform(as(alice, post("/d/" + doc + "/grants/" + bob.id() + "/revoke")).with(csrf()))
                .andExpect(status().is3xxRedirection());
        for (String route : contentRoutes) {
            mvc.perform(as(bob, get(route))).andExpect(status().isNotFound());
        }
    }

    @Test
    void revokedDocumentDisappearsFromSharedWithMe() throws Exception {
        mvc.perform(as(bob, get("/api/documents/shared"))).andExpect(jsonPath("$.length()").value(1));
        revoke(alice, doc, bob);
        mvc.perform(as(bob, get("/api/documents/shared"))).andExpect(jsonPath("$").isEmpty());
        MvcResult page = mvc.perform(as(bob, get("/shared"))).andExpect(status().isOk()).andReturn();
        assertThat(body(page)).doesNotContain("minutes.txt");
    }

    @Test
    void revokedGrantIsKeptAsHistoryButNoLongerCounts() throws Exception {
        revoke(alice, doc, bob);
        AccessGrant grant = mongo.findOne(query(where("documentId").is(doc).and("granteeId").is(bob.id())),
                AccessGrant.class);
        assertThat(grant).isNotNull();
        assertThat(grant.status()).isEqualTo(GrantStatus.REVOKED);
        assertThat(grant.revokedBy()).isEqualTo(alice.id());
    }

    @Test
    void sharingAgainAfterRevokeRestoresAccess() throws Exception {
        revoke(alice, doc, bob);
        mvc.perform(as(bob, get("/api/documents/" + doc))).andExpect(status().isNotFound());
        share(alice, doc, bob, "VIEW");
        mvc.perform(as(bob, get("/api/documents/" + doc))).andExpect(status().isOk());
        mvc.perform(as(bob, get("/api/documents/" + doc + "/download"))).andExpect(status().isForbidden());
    }

    @Test
    void deletingTheDocumentEndsEveryGrantImmediately() throws Exception {
        mvc.perform(as(alice, delete("/api/documents/" + doc)).with(csrf())).andExpect(status().isNoContent());
        for (String route : contentRoutes) {
            mvc.perform(as(bob, get(route))).andExpect(status().isNotFound());
        }
        AccessGrant grant = mongo.findOne(query(where("documentId").is(doc)), AccessGrant.class);
        assertThat(grant.status()).isEqualTo(GrantStatus.REVOKED);
    }
}
