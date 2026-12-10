package com.trustvault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.trustvault.access.AccessGrant;
import com.trustvault.access.GrantStatus;
import com.trustvault.support.Persona;
import com.trustvault.support.VaultTestBase;
import com.trustvault.vault.DocumentStatus;
import com.trustvault.vault.VaultDocument;

/** G4: only the owner (or an admin) can share, revoke or delete. Naming someone else's id is refused. */
class G4OwnerOnlyTest extends VaultTestBase {

    private Persona alice;
    private Persona bob;
    private Persona mallory;
    private String doc;

    @BeforeEach
    void setUp() throws Exception {
        alice = persona("Alice");
        bob = persona("Bob");
        mallory = persona("Mallory");
        doc = uploadText(alice, "plan.txt", "Five-year plan");
        share(alice, doc, bob, "VIEW");
    }

    @Test
    void strangerCannotShareSomeoneElsesDocument() throws Exception {
        mvc.perform(as(mallory, post("/api/documents/" + doc + "/grants")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shareJson(mallory.email(), "DOWNLOAD")))
                .andExpect(status().isNotFound());
        mvc.perform(as(mallory, get("/api/documents/" + doc))).andExpect(status().isNotFound());
        assertThat(mongo.count(query(where("documentId").is(doc)), AccessGrant.class)).isEqualTo(1);
    }

    @Test
    void T06_strangerCannotRevokeSomeoneElsesGrant() throws Exception {
        mvc.perform(as(mallory, delete("/api/documents/" + doc + "/grants/" + bob.id())).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(as(bob, get("/api/documents/" + doc))).andExpect(status().isOk());
    }

    @Test
    void T06_aGrantCannotBeReachedThroughADifferentDocument() throws Exception {
        String malloryDoc = uploadText(mallory, "mine.txt", "mallory's own file");
        // Mallory manages her own document, and names Bob's user id: there is no grant on HER
        // document, and the lookup is scoped by document, so Alice's grant is untouchable.
        mvc.perform(as(mallory, delete("/api/documents/" + malloryDoc + "/grants/" + bob.id())).with(csrf()))
                .andExpect(status().isNotFound());
        AccessGrant grant = mongo.findOne(query(where("documentId").is(doc)), AccessGrant.class);
        assertThat(grant.status()).isEqualTo(GrantStatus.ACTIVE);
    }

    @Test
    void strangerCannotDeleteSomeoneElsesDocument() throws Exception {
        mvc.perform(as(mallory, delete("/api/documents/" + doc)).with(csrf())).andExpect(status().isNotFound());
        VaultDocument stored = mongo.findById(doc, VaultDocument.class);
        assertThat(stored.status()).isEqualTo(DocumentStatus.ACTIVE);
    }

    @Test
    void strangerCannotUseTheUiFormsEither() throws Exception {
        mvc.perform(as(mallory, post("/d/" + doc + "/share")).with(csrf())
                        .param("email", mallory.email()).param("level", "DOWNLOAD"))
                .andExpect(status().isNotFound());
        mvc.perform(as(mallory, post("/d/" + doc + "/grants/" + bob.id() + "/revoke")).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(as(mallory, post("/d/" + doc + "/delete")).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(as(mallory, get("/d/" + doc + "/manage"))).andExpect(status().isNotFound());
        assertThat(mongo.findById(doc, VaultDocument.class).status()).isEqualTo(DocumentStatus.ACTIVE);
    }

    @Test
    void granteeCannotShareRevokeOrDelete() throws Exception {
        mvc.perform(as(bob, post("/d/" + doc + "/share")).with(csrf())
                        .param("email", mallory.email()).param("level", "VIEW"))
                .andExpect(status().isForbidden());
        mvc.perform(as(bob, delete("/api/documents/" + doc)).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(as(bob, get("/d/" + doc + "/manage"))).andExpect(status().isForbidden());
        assertThat(mongo.findById(doc, VaultDocument.class).status()).isEqualTo(DocumentStatus.ACTIVE);
    }

    @Test
    void T24_adminCanManageButCannotReadContentWithoutAGrant() throws Exception {
        Persona root = admin();
        mvc.perform(as(root, get("/api/documents/" + doc))).andExpect(status().isForbidden());
        mvc.perform(as(root, get("/api/documents/" + doc + "/download"))).andExpect(status().isForbidden());
        mvc.perform(as(root, get("/api/documents/" + doc + "/grants"))).andExpect(status().isOk());
        mvc.perform(as(root, delete("/api/documents/" + doc + "/grants/" + bob.id())).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(as(bob, get("/api/documents/" + doc))).andExpect(status().isNotFound());
    }

    @Test
    void T24_adminCannotGrantThemselvesAccess() throws Exception {
        Persona root = admin();
        mvc.perform(as(root, post("/api/documents/" + doc + "/grants")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shareJson(root.email(), "DOWNLOAD")))
                .andExpect(status().isBadRequest());
        mvc.perform(as(root, get("/api/documents/" + doc + "/download"))).andExpect(status().isForbidden());
    }

    @Test
    void ownerCanShareRevokeAndDelete() throws Exception {
        share(alice, doc, mallory, "DOWNLOAD");
        mvc.perform(as(mallory, get("/api/documents/" + doc + "/download"))).andExpect(status().isOk());
        revoke(alice, doc, mallory);
        mvc.perform(as(alice, delete("/api/documents/" + doc)).with(csrf())).andExpect(status().isNoContent());
        assertThat(mongo.findById(doc, VaultDocument.class).status()).isEqualTo(DocumentStatus.DELETED);
    }
}
