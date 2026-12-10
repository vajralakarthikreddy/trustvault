package com.trustvault.access;

import java.util.Locale;

/** The level an owner grants to another user. DOWNLOAD includes VIEW. */
public enum AccessLevel {
    VIEW,
    DOWNLOAD;

    /** Strict parsing of user input: anything other than VIEW or DOWNLOAD is rejected (null). */
    public static AccessLevel parseOrNull(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "VIEW" -> VIEW;
            case "DOWNLOAD" -> DOWNLOAD;
            default -> null;
        };
    }
}
