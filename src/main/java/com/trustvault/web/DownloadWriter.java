package com.trustvault.web;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;

import com.trustvault.vault.OpenedFile;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Streams an authorized download. Shared by the UI and the API so both send identical headers:
 * <ul>
 *   <li>application/octet-stream + attachment: the browser saves the file instead of rendering it,
 *       so an uploaded file can never run script on our origin;</li>
 *   <li>filename* is RFC 5987-encoded by Spring, so a crafted file name cannot inject headers;</li>
 *   <li>no-store: no browser or proxy cache keeps a copy after access is revoked.</li>
 * </ul>
 * Range requests are not supported, so one download is one request is one ledger event.
 */
public final class DownloadWriter {

    private DownloadWriter() {
    }

    public static void write(OpenedFile file, HttpServletResponse response) throws IOException {
        try (InputStream in = file.stream()) {
            response.setStatus(HttpServletResponse.SC_OK);
            response.setContentType("application/octet-stream");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                    .filename(file.document().fileName(), StandardCharsets.UTF_8)
                    .build()
                    .toString());
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            response.setContentLengthLong(file.document().sizeBytes());
            OutputStream out = response.getOutputStream();
            in.transferTo(out);
            out.flush();
        }
    }
}
