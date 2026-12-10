package com.trustvault.common;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Public identifiers: a type prefix plus 128 random bits (22 base64url characters).
 *
 * They are unguessable, but that is defence in depth only. Authorization never relies on
 * an id being secret: the Gatekeeper checks every request. MongoDB ObjectIds (which embed a
 * timestamp and a counter) are never exposed.
 */
public final class Ids {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private static final Pattern DOCUMENT = Pattern.compile("^doc_[A-Za-z0-9_-]{22}$");
    private static final Pattern USER = Pattern.compile("^usr_[A-Za-z0-9_-]{22}$");
    private static final Pattern GRANT = Pattern.compile("^grt_[A-Za-z0-9_-]{22}$");

    private Ids() {
    }

    public static String newDocumentId() {
        return "doc_" + random128();
    }

    public static String newUserId() {
        return "usr_" + random128();
    }

    public static String newGrantId() {
        return "grt_" + random128();
    }

    public static boolean isDocumentId(String value) {
        return value != null && DOCUMENT.matcher(value).matches();
    }

    public static boolean isUserId(String value) {
        return value != null && USER.matcher(value).matches();
    }

    public static boolean isGrantId(String value) {
        return value != null && GRANT.matcher(value).matches();
    }

    private static String random128() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return ENCODER.encodeToString(bytes);
    }
}
