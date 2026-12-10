package com.trustvault.vault;

/** A row on "My documents". */
public record OwnedDocument(VaultDocument document, long sharedWith) {
}
