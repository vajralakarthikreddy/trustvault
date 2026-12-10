package com.trustvault.vault;

import com.trustvault.access.Relation;

/** The document page: metadata, the actor's relation to it, and the preview. */
public record DocumentView(VaultDocument document, Relation relation, Preview preview, String ownerName,
        String ownerEmail) {
}
