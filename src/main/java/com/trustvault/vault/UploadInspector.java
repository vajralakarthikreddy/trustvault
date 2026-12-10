package com.trustvault.vault;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.apache.tika.Tika;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.trustvault.common.BadRequestException;
import com.trustvault.config.VaultProperties;

/**
 * Upload checks (threats T12, T13):
 * <ul>
 *   <li>size limit (also enforced by the servlet container before the bytes reach us);</li>
 *   <li>the type is detected from the file's own bytes (magic numbers) with Apache Tika,
 *       never from the browser's Content-Type header;</li>
 *   <li>only PDF, PNG, JPEG and plain text are accepted. HTML, SVG, XML and executables are
 *       refused, because they could run script if a browser ever rendered them;</li>
 *   <li>the extension must agree with the detected type (no "invoice.pdf" that is really HTML);</li>
 *   <li>the file name is reduced to a safe display name (no paths or control characters).</li>
 * </ul>
 */
@Component
public class UploadInspector {

    static final Map<String, Set<String>> ALLOWED = Map.of(
            "application/pdf", Set.of("pdf"),
            "image/png", Set.of("png"),
            "image/jpeg", Set.of("jpg", "jpeg"),
            "text/plain", Set.of("txt", "md", "csv"));

    private static final int MAX_NAME = 120;

    private final Tika tika = new Tika();
    private final long maxBytes;

    public UploadInspector(VaultProperties props) {
        this.maxBytes = props.maxUploadBytes() > 0 ? props.maxUploadBytes() : 10L * 1024 * 1024;
    }

    public InspectedUpload inspect(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Choose a non-empty file to upload.");
        }
        if (file.getSize() > maxBytes) {
            throw new BadRequestException("Files can be at most " + (maxBytes / (1024 * 1024)) + " MB.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("The upload could not be read. Please try again.");
        }
        if (bytes.length == 0 || bytes.length > maxBytes) {
            throw new BadRequestException("Files must be between 1 byte and " + (maxBytes / (1024 * 1024)) + " MB.");
        }

        String fileName = safeFileName(file.getOriginalFilename());
        String extension = extensionOf(fileName);
        String detected = baseType(tika.detect(bytes));

        Set<String> allowedExtensions = ALLOWED.get(detected);
        if (allowedExtensions == null) {
            throw new BadRequestException("This file type is not allowed. Upload a PDF, PNG, JPEG, TXT, MD or CSV file.");
        }
        if (!allowedExtensions.contains(extension)) {
            throw new BadRequestException("The file name ends in ." + (extension.isEmpty() ? "(nothing)" : extension)
                    + " but its content is " + detected + ". Rename it or upload the right file.");
        }
        return new InspectedUpload(fileName, detected, bytes, sha256(bytes));
    }

    /** "../../etc/report.pdf" becomes "report.pdf"; control characters and leading dots are removed. */
    static String safeFileName(String original) {
        String name = original == null ? "" : original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        name = name.replaceAll("\\p{Cntrl}", "").trim();
        name = name.replaceAll("^\\.+", "");
        if (name.isBlank()) {
            name = "document";
        }
        if (name.length() > MAX_NAME) {
            String extension = extensionOf(name);
            int keep = MAX_NAME - (extension.isEmpty() ? 0 : extension.length() + 1);
            name = name.substring(0, keep) + (extension.isEmpty() ? "" : "." + extension);
        }
        return name;
    }

    static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String baseType(String mediaType) {
        if (mediaType == null) {
            return "application/octet-stream";
        }
        int semicolon = mediaType.indexOf(';');
        return (semicolon >= 0 ? mediaType.substring(0, semicolon) : mediaType).trim().toLowerCase(Locale.ROOT);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
