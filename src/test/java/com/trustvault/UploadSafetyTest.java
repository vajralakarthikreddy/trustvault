package com.trustvault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import com.trustvault.support.Persona;
import com.trustvault.support.TestFiles;
import com.trustvault.support.VaultTestBase;
import com.trustvault.vault.VaultDocument;

/** Uploads and downloads: T12 (XSS), T13 (malicious files), T14 (injection), T19 (header injection). */
class UploadSafetyTest extends VaultTestBase {

    private Persona alice;

    @BeforeEach
    void setUp() throws Exception {
        alice = persona("Alice");
    }

    private int uploadStatus(String name, String contentType, byte[] bytes) throws Exception {
        return mvc.perform(multipart("/api/documents")
                        .file(new MockMultipartFile("file", name, contentType, bytes))
                        .session(alice.session())
                        .with(csrf()))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void T12_htmlDisguisedAsAPdfIsRejected() throws Exception {
        byte[] html = "<html><body><script>alert(document.cookie)</script></body></html>".getBytes(StandardCharsets.UTF_8);
        assertThat(uploadStatus("invoice.pdf", "application/pdf", html)).isEqualTo(400);
    }

    @Test
    void T12_svgIsRejectedBecauseItCanCarryScript() throws Exception {
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
                .getBytes(StandardCharsets.UTF_8);
        assertThat(uploadStatus("logo.svg", "image/svg+xml", svg)).isEqualTo(400);
    }

    @Test
    void T13_extensionMustMatchTheRealContent() throws Exception {
        assertThat(uploadStatus("photo.pdf", "application/pdf", TestFiles.png(20, 20))).isEqualTo(400);
        assertThat(uploadStatus("report.png", "image/png", TestFiles.pdf("hello"))).isEqualTo(400);
    }

    @Test
    void T13_oversizedAndEmptyFilesAreRejected() throws Exception {
        byte[] big = new byte[10 * 1024 * 1024 + 1];
        Arrays.fill(big, (byte) 'a');
        assertThat(uploadStatus("big.txt", "text/plain", big)).isEqualTo(400);
        assertThat(uploadStatus("empty.txt", "text/plain", new byte[0])).isEqualTo(400);
    }

    @Test
    void allowedTypesAreAccepted() throws Exception {
        assertThat(uploadStatus("a.pdf", "application/pdf", TestFiles.pdf("ok"))).isEqualTo(201);
        assertThat(uploadStatus("b.png", "image/png", TestFiles.png(40, 30))).isEqualTo(201);
        assertThat(uploadStatus("c.txt", "text/plain", "plain".getBytes(StandardCharsets.UTF_8))).isEqualTo(201);
        assertThat(uploadStatus("d.csv", "text/csv", "a,b\n1,2\n".getBytes(StandardCharsets.UTF_8))).isEqualTo(201);
        assertThat(uploadStatus("e.md", "text/markdown", "# Title".getBytes(StandardCharsets.UTF_8))).isEqualTo(201);
    }

    @Test
    void T12_fileNamesLosePathsAndAreAlwaysEscapedWhenShown() throws Exception {
        String id = uploadText(alice, "..\\..\\<img src=x onerror=alert(1)>.txt", "hello");
        VaultDocument stored = mongo.findById(id, VaultDocument.class);
        assertThat(stored.fileName()).isEqualTo("<img src=x onerror=alert(1)>.txt");

        MvcResult page = mvc.perform(as(alice, get("/documents"))).andExpect(status().isOk()).andReturn();
        assertThat(body(page)).doesNotContain("<img src=x onerror=alert(1)>").contains("&lt;img src=x");
    }

    @Test
    void downloadsAreAttachmentsThatBrowsersWillNotRenderOrCache() throws Exception {
        String id = uploadText(alice, "notes.txt", "hello");
        MvcResult result = mvc.perform(as(alice, get("/api/documents/" + id + "/download")))
                .andExpect(status().isOk()).andReturn();
        assertThat(result.getResponse().getContentType()).startsWith("application/octet-stream");
        assertThat(result.getResponse().getHeader("Content-Disposition")).startsWith("attachment");
        assertThat(result.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    void T19_aCraftedFileNameCannotInjectResponseHeaders() throws Exception {
        String id = uploadText(alice, "evil\"\r\nX-Injected: yes.txt", "hello");
        MvcResult result = mvc.perform(as(alice, get("/d/" + id + "/download")))
                .andExpect(status().isOk()).andReturn();
        assertThat(result.getResponse().getHeader("X-Injected")).isNull();
        assertThat(result.getResponse().getHeader("Content-Disposition")).doesNotContain("\r").doesNotContain("\n");
    }

    @Test
    void T14_operatorInjectionInJsonIsRejected() throws Exception {
        String id = uploadText(alice, "x.txt", "x");
        mvc.perform(as(alice, post("/api/documents/" + id + "/grants")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":{\"$ne\":null},\"level\":\"DOWNLOAD\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(as(alice, post("/api/documents/" + id + "/grants")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"x@example.test\",\"level\":\"OWNER\"}"))
                .andExpect(status().isBadRequest());
    }
}
