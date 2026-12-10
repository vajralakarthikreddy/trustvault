package com.trustvault.ledger;

import java.time.Instant;

/** A read-only copy of one ledger event, for display and the API. */
public record LedgerView(
        long seq,
        Instant at,
        String actorId,
        String actorEmail,
        String action,
        String documentId,
        String documentName,
        String subjectUserId,
        String subjectEmail,
        String detail,
        String outcome,
        String ip,
        String prevMac,
        String mac) {

    public boolean denied() {
        return Outcome.DENIED.name().equals(outcome);
    }
}
