package com.trustvault.vault;

import java.util.List;

/**
 * What a VIEW request returns instead of the original file: rendered page images
 * (watermarked), a re-encoded image (watermarked), escaped text, or nothing.
 */
public record Preview(Kind kind, List<String> images, String text, String note) {

    public enum Kind {
        PAGES,
        IMAGE,
        TEXT,
        UNAVAILABLE
    }

    public static Preview unavailable(String note) {
        return new Preview(Kind.UNAVAILABLE, List.of(), null, note);
    }

    public boolean hasImages() {
        return images != null && !images.isEmpty();
    }

    public boolean isText() {
        return kind == Kind.TEXT;
    }
}
