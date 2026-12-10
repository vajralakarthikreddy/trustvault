package com.trustvault.vault;

import java.time.Instant;

import com.trustvault.access.AccessLevel;

/** A row on "Shared with me". */
public record SharedDocument(VaultDocument document, String ownerName, String ownerEmail, AccessLevel level,
        Instant sharedAt) {
}
