package com.trustvault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.trustvault.support.Persona;
import com.trustvault.support.TestFiles;
import com.trustvault.support.VaultTestBase;

/** G3: VIEW cannot download; only the owner changes sharing. Enforced on the server. */
class G3PermissionLevelTest extends VaultTestBase {

    private static final String SECRET = "Merger draft: TOPSECRET-G3-2209";

    private Persona alice;
    private Persona bob;
    private Persona mallory;
    private String doc;

    @BeforeEach
    void setUp() throws Exception {
        alice = persona("Alice");
        bob = persona("Bob");
        mallory = persona("Mallory");
        doc = uploadText(alice, "merger.txt", SECRET);
        share(alice, doc, bob, "VIEW");
    }

    @Test
    void viewGrantSeesThePreviewMarkedViewOnly() throws Exception {
        MvcResult page = mvc.perform(as(bob, get("/d/" + doc))).andExpect(status().isOk()).andReturn();
        assertThat(body(page)).contains("VIEW ONLY").doesNotContain("Download original");
        mvc.perform(as(bob, get("/api/documents/" + doc)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.yourAccess").value("GRANTEE_VIEW"))
                .andExpect(jsonPath("$.canDownload").value(false));
    }

    @Test
    void T03_viewGrantCannotDownloadThroughTheUiOrTheApi() throws Exception {
        for (String route : new String[] {"/d/" + doc + "/download", "/api/documents/" + doc + "/download"}) {
            MvcResult result = mvc.perform(as(bob, get(route))).andExpect(status().isForbidden()).andReturn();
            assertThat(result.getResponse().getHeader("Content-Disposition")).as(route).isNull();
            assertThat(body(result)).as(route).doesNotContain(SECRET);
        }
    }

    @Test
    void upgradingToDownloadAllowsTheOriginalBytes() throws Exception {
        share(alice, doc, bob, "DOWNLOAD");
        MvcResult result = mvc.perform(as(bob, get("/api/documents/" + doc + "/download")))
                .andExpect(status().isOk()).andReturn();
        assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).isEqualTo(SECRET);
    }

    @Test
    void downgradingToViewBlocksDownloadAgainImmediately() throws Exception {
        share(alice, doc, bob, "DOWNLOAD");
        mvc.perform(as(bob, get("/api/documents/" + doc + "/download"))).andExpect(status().isOk());
        share(alice, doc, bob, "VIEW");
        mvc.perform(as(bob, get("/api/documents/" + doc + "/download"))).andExpect(status().isForbidden());
    }

    @Test
    void viewNeverReturnsTheOriginalPdfBytesOrItsText() throws Exception {
        String pdf = upload(alice, "contract.pdf", "application/pdf", TestFiles.pdf("Clause 7: TOPSECRET-PDF-5521"));
        share(alice, pdf, bob, "VIEW");

        MvcResult api = mvc.perform(as(bob, get("/api/documents/" + pdf)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.previewKind").value("PAGES"))
                .andReturn();
        String json = body(api);
        assertThat(json).contains("data:image/png;base64,");
        assertThat(json).doesNotContain("%PDF").doesNotContain("TOPSECRET-PDF-5521");

        MvcResult page = mvc.perform(as(bob, get("/d/" + pdf))).andExpect(status().isOk()).andReturn();
        assertThat(body(page)).doesNotContain("%PDF").doesNotContain("TOPSECRET-PDF-5521");
    }

    @Test
    void T07_granteeCannotShareFurther() throws Exception {
        mvc.perform(as(bob, post("/api/documents/" + doc + "/grants")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shareJson(mallory.email(), "DOWNLOAD")))
                .andExpect(status().isForbidden());
        mvc.perform(as(mallory, get("/api/documents/" + doc))).andExpect(status().isNotFound());
    }

    @Test
    void T07_granteeCannotChangeOrRemoveAccessEvenTheirOwn() throws Exception {
        mvc.perform(as(bob, post("/api/documents/" + doc + "/grants")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shareJson(bob.email(), "DOWNLOAD")))
                .andExpect(status().isForbidden());
        mvc.perform(as(bob, delete("/api/documents/" + doc + "/grants/" + bob.id())).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(as(bob, get("/api/documents/" + doc + "/download"))).andExpect(status().isForbidden());
    }
}
