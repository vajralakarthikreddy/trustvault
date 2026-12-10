package com.trustvault.vault;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Unit tests for file-name cleaning (no database needed). */
class UploadInspectorTest {

    @Test
    void pathsAreRemoved() {
        assertThat(UploadInspector.safeFileName("../../etc/passwd.txt")).isEqualTo("passwd.txt");
        assertThat(UploadInspector.safeFileName("C:\\Users\\me\\report.pdf")).isEqualTo("report.pdf");
    }

    @Test
    void controlCharactersAndLeadingDotsAreRemoved() {
        assertThat(UploadInspector.safeFileName("a\r\nb.txt")).isEqualTo("ab.txt");
        assertThat(UploadInspector.safeFileName("...hidden.txt")).isEqualTo("hidden.txt");
    }

    @Test
    void emptyNamesGetADefault() {
        assertThat(UploadInspector.safeFileName(null)).isEqualTo("document");
        assertThat(UploadInspector.safeFileName("   ")).isEqualTo("document");
    }

    @Test
    void longNamesAreShortenedButKeepTheirExtension() {
        String name = UploadInspector.safeFileName("x".repeat(300) + ".pdf");
        assertThat(name).hasSize(120).endsWith(".pdf");
    }

    @Test
    void extensionsAreLowerCased() {
        assertThat(UploadInspector.extensionOf("REPORT.PDF")).isEqualTo("pdf");
        assertThat(UploadInspector.extensionOf("noextension")).isEmpty();
    }
}
