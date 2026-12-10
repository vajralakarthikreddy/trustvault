package com.trustvault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import com.trustvault.support.Persona;
import com.trustvault.support.VaultTestBase;

/** G1: a user cannot reach a document that is not shared with them, by any route. */
class G1UnauthorizedAccessTest extends VaultTestBase {

    private static final String SECRET = "Q3 salary bands: TOPSECRET-G1-7731";

    private Persona alice;
    private Persona mallory;
    private String doc;

    @BeforeEach
    void setUp() throws Exception {
        alice = persona("Alice");
        mallory = persona("Mallory");
        doc = uploadText(alice, "salaries.txt", SECRET);
    }

    @Test
    void ownerCanOpenTheirOwnDocument() throws Exception {
        MvcResult result = mvc.perform(as(alice, get("/d/" + doc))).andExpect(status().isOk()).andReturn();
        assertThat(body(result)).contains(SECRET);
    }

    @Test
    void T01_strangerCannotOpenTheDocumentPage() throws Exception {
        MvcResult result = mvc.perform(as(mallory, get("/d/" + doc))).andExpect(status().isNotFound()).andReturn();
        assertThat(body(result)).doesNotContain(SECRET).doesNotContain("salaries.txt");
    }

    @Test
    void T01_strangerCannotDownloadByDirectLink() throws Exception {
        MvcResult result = mvc.perform(as(mallory, get("/d/" + doc + "/download")))
                .andExpect(status().isNotFound()).andReturn();
        assertThat(body(result)).doesNotContain(SECRET);
    }

    @Test
    void T02_strangerCannotUseTheApiDirectly() throws Exception {
        for (String path : List.of("/api/documents/" + doc, "/api/documents/" + doc + "/download",
                "/api/documents/" + doc + "/grants", "/api/documents/" + doc + "/events")) {
            MvcResult result = mvc.perform(as(mallory, get(path))).andExpect(status().isNotFound()).andReturn();
            assertThat(body(result)).as(path).doesNotContain(SECRET).doesNotContain("salaries.txt");
        }
    }

    @Test
    void T01_guessedChangedOrMalformedIdsAreRefusedExactlyLikeMissingOnes() throws Exception {
        String changedLastChar = doc.substring(0, doc.length() - 1) + (doc.endsWith("A") ? "B" : "A");
        for (String id : List.of(changedLastChar, "doc_AAAAAAAAAAAAAAAAAAAAAA", "doc_123", "1", "DOC_" + doc.substring(4),
                "usr_" + doc.substring(4))) {
            MvcResult result = mvc.perform(as(alice, get("/api/documents/" + id))).andReturn();
            assertThat(result.getResponse().getStatus()).as("id %s", id).isEqualTo(404);
        }
        // a stranger probing a REAL id gets the very same answer as for a fake one
        String realIdBody = body(mvc.perform(as(mallory, get("/api/documents/" + doc))).andReturn());
        String fakeIdBody = body(mvc.perform(as(mallory, get("/api/documents/doc_AAAAAAAAAAAAAAAAAAAAAA"))).andReturn());
        assertThat(realIdBody).isEqualTo(fakeIdBody);
    }

    @Test
    void unauthenticatedApiCallsGet401() throws Exception {
        mvc.perform(get("/api/documents/" + doc)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/documents/" + doc + "/download")).andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticatedPageRequestsAreSentToLogin() throws Exception {
        mvc.perform(get("/d/" + doc)).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/**/login"));
    }

    @Test
    void newUploadsArePrivateByDefault() throws Exception {
        mvc.perform(as(mallory, get("/api/documents/shared")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(as(mallory, get("/api/documents")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void T23_deletedDocumentIsUnreachableEvenForItsOwner() throws Exception {
        mvc.perform(as(alice, delete("/api/documents/" + doc)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(as(alice, get("/api/documents/" + doc))).andExpect(status().isNotFound());
        mvc.perform(as(alice, get("/d/" + doc + "/download"))).andExpect(status().isNotFound());
    }
}
