package com.trustvault.vault;

/** An upload that passed every check in {@link UploadInspector}. */
public record InspectedUpload(String fileName, String contentType, byte[] bytes, String sha256) {

    public long size() {
        return bytes.length;
    }
}
