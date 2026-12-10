package com.trustvault.web.ui;

import java.util.Locale;

/** What the page chrome (sidebar, top bar) shows about the signed-in user. */
public record CurrentUser(String id, String displayName, String email, boolean admin) {

    public String initials() {
        String[] parts = displayName == null ? new String[0] : displayName.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (!part.isEmpty() && sb.length() < 2) {
                sb.append(part.charAt(0));
            }
        }
        return sb.length() == 0 ? "?" : sb.toString().toUpperCase(Locale.ROOT);
    }

    public String roleLabel() {
        return admin ? "Admin" : "Member";
    }
}
