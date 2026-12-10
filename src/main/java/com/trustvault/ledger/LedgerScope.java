package com.trustvault.ledger;

import java.util.Collection;
import java.util.Set;

/**
 * Which events a reader may see. Built by services that have already authorized the reader;
 * the ledger only translates the scope into a query.
 */
public record LedgerScope(Set<String> documentIds, String actorId, boolean everything) {

    /** Events about one document (its owner's "document trail"). */
    public static LedgerScope document(String documentId) {
        return new LedgerScope(Set.of(documentId), null, false);
    }

    /** Events about documents in the set (e.g. all documents a user owns). */
    public static LedgerScope documents(Collection<String> documentIds) {
        return new LedgerScope(Set.copyOf(documentIds), null, false);
    }

    /** Events about the user's own documents, plus the user's own actions anywhere. */
    public static LedgerScope activityOf(Collection<String> ownedDocumentIds, String actorId) {
        return new LedgerScope(Set.copyOf(ownedDocumentIds), actorId, false);
    }

    /** The whole ledger (admins only; enforced by the caller and by URL security). */
    public static LedgerScope all() {
        return new LedgerScope(Set.of(), null, true);
    }
}
