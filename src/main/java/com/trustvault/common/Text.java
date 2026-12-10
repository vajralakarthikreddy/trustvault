package com.trustvault.common;

import java.util.Locale;

/** Small input-cleaning helpers. Output escaping is done by Thymeleaf (th:text) and Jackson. */
public final class Text {

    private Text() {
    }

    /** Removes control characters, trims, and caps the length. Never returns null. */
    public static String clean(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String cleaned = value.replaceAll("\\p{Cntrl}", "").trim();
        return cleaned.length() > maxLength ? cleaned.substring(0, maxLength) : cleaned;
    }

    /** Lower-cased, trimmed email used as the account key. Never returns null. */
    public static String email(String value) {
        return clean(value, 254).toLowerCase(Locale.ROOT);
    }
}
