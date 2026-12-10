package com.trustvault.access;

import com.trustvault.vault.VaultDocument;

/** The Gatekeeper's "yes": the document, freshly loaded, and how the actor relates to it. */
public record Permit(VaultDocument document, Relation relation) {
}
