package com.trustvault.ledger;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

import com.trustvault.config.VaultProperties;

/**
 * Computes the HMAC-SHA256 that links each ledger event to the one before it.
 *
 * mac(n) = HMAC(key, canonical(event n fields) + prevMac) where prevMac = mac(n-1).
 * Editing, deleting or reordering any stored event breaks every MAC after it, and
 * without the key (kept in an environment variable, never in the database) an attacker
 * with database access cannot recompute a valid chain.
 */
@Component
public class LedgerMac {

    /** prevMac of the genesis event (seq 0). */
    public static final String GENESIS_PREV = "0".repeat(64);

    private final SecretKeySpec key;

    public LedgerMac(VaultProperties props) {
        byte[] raw = decode(props.ledgerKey());
        if (raw.length < 32) {
            throw new IllegalStateException(
                    "tv.ledger-key (TV_LEDGER_KEY) must be base64 of at least 32 bytes. Generate one with: openssl rand -base64 48");
        }
        this.key = new SecretKeySpec(raw, "HmacSHA256");
    }

    public String sign(String canonical) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is not available", e);
        }
    }

    /**
     * Unambiguous text form of an event: every field is length-prefixed ("5:alice"), and null
     * is written as "~", so no choice of field values can make two different events
     * produce the same canonical string.
     */
    public static String canonical(long seq, long atEpochMillis, String... fields) {
        StringBuilder sb = new StringBuilder(256);
        sb.append(seq).append('|').append(atEpochMillis);
        for (String field : fields) {
            sb.append('|');
            if (field == null) {
                sb.append('~');
            } else {
                sb.append(field.length()).append(':').append(field);
            }
        }
        return sb.toString();
    }

    private static byte[] decode(String base64) {
        if (base64 == null || base64.isBlank()) {
            return new byte[0];
        }
        try {
            return Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException notBase64) {
            return new byte[0];
        }
    }
}
