package com.trustvault.access;

import java.util.List;

import com.trustvault.vault.VaultDocument;

/** Everything the "Manage access" page needs, after a MANAGE check. */
public record ManageView(VaultDocument document, Relation relation, List<GrantRow> grants) {
}
