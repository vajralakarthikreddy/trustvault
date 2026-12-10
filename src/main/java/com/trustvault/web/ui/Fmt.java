package com.trustvault.web.ui;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.trustvault.config.VaultProperties;

/** Formatting helpers for templates, used as ${@fmt.time(...)}. Display only, no logic. */
@Component("fmt")
public class Fmt {

    private static final Map<String, String> ACTION_LABELS = Map.ofEntries(
            Map.entry("GENESIS", "Ledger created"),
            Map.entry("USER_REGISTERED", "Account created"),
            Map.entry("LOGIN_SUCCESS", "Signed in"),
            Map.entry("LOGIN_FAILURE", "Failed sign-in"),
            Map.entry("LOGOUT", "Signed out"),
            Map.entry("UPLOAD", "Uploaded"),
            Map.entry("SHARE", "Shared"),
            Map.entry("SHARE_UPDATED", "Access changed"),
            Map.entry("REVOKE", "Revoked"),
            Map.entry("VIEW", "Viewed"),
            Map.entry("DOWNLOAD", "Downloaded"),
            Map.entry("DELETE", "Deleted"),
            Map.entry("ACCESS_DENIED", "Access denied"));

    private static final Map<String, String> KIND_LABELS = Map.of(
            "application/pdf", "PDF",
            "image/png", "PNG image",
            "image/jpeg", "JPEG image",
            "text/plain", "Text");

    private final DateTimeFormatter timeFormat;
    private final DateTimeFormatter dayFormat;

    public Fmt(VaultProperties props) {
        ZoneId zone = zoneOrUtc(props.displayZone());
        this.timeFormat = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm:ss z", Locale.ENGLISH).withZone(zone);
        this.dayFormat = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH).withZone(zone);
    }

    public String time(Instant instant) {
        return instant == null ? "-" : timeFormat.format(instant);
    }

    public String day(Instant instant) {
        return instant == null ? "-" : dayFormat.format(instant);
    }

    public String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.ENGLISH, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.ENGLISH, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    public String kind(String contentType) {
        return KIND_LABELS.getOrDefault(contentType, contentType);
    }

    public String action(String action) {
        return ACTION_LABELS.getOrDefault(action, action);
    }

    /** CSS modifier for the action badge. */
    public String tone(String action) {
        if (action == null) {
            return "neutral";
        }
        return switch (action) {
            case "ACCESS_DENIED", "LOGIN_FAILURE", "DELETE", "REVOKE" -> "deny";
            case "SHARE", "SHARE_UPDATED", "UPLOAD", "USER_REGISTERED" -> "ok";
            default -> "neutral";
        };
    }

    public String shortMac(String mac) {
        if (mac == null || mac.length() < 12) {
            return mac == null ? "-" : mac;
        }
        return mac.substring(0, 6) + "…" + mac.substring(mac.length() - 4);
    }

    private static ZoneId zoneOrUtc(String zone) {
        try {
            return zone == null || zone.isBlank() ? ZoneId.of("UTC") : ZoneId.of(zone.trim());
        } catch (RuntimeException invalid) {
            return ZoneId.of("UTC");
        }
    }
}
