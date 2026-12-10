package com.trustvault.ledger;

import com.trustvault.common.Actor;

/**
 * What a caller asks the ledger to record. The ledger itself adds the sequence number,
 * the server timestamp and the MAC chain; callers can never supply those.
 */
public record LedgerEntry(
        String actorId,
        String actorEmail,
        LedgerAction action,
        String documentId,
        String documentName,
        String subjectUserId,
        String subjectEmail,
        String detail,
        Outcome outcome,
        String ip) {

    /** An action performed by a signed-in user. */
    public static LedgerEntry by(Actor actor, LedgerAction action) {
        return new LedgerEntry(actor.userId(), actor.email(), action, null, null, null, null, null,
                Outcome.ALLOWED, actor.ip());
    }

    /** An action by someone not (yet) signed in, such as a failed login attempt. */
    public static LedgerEntry anonymous(String attemptedEmail, String ip, LedgerAction action) {
        return new LedgerEntry(null, attemptedEmail, action, null, null, null, null, null, Outcome.ALLOWED, ip);
    }

    /** An action performed by the application itself, such as seeding the first admin. */
    public static LedgerEntry system(LedgerAction action, String detail) {
        return new LedgerEntry(null, "system", action, null, null, null, null, detail, Outcome.ALLOWED, null);
    }

    public LedgerEntry document(String id, String name) {
        return new LedgerEntry(actorId, actorEmail, action, id, name, subjectUserId, subjectEmail, detail, outcome, ip);
    }

    public LedgerEntry subject(String userId, String email) {
        return new LedgerEntry(actorId, actorEmail, action, documentId, documentName, userId, email, detail, outcome, ip);
    }

    public LedgerEntry detail(String text) {
        return new LedgerEntry(actorId, actorEmail, action, documentId, documentName, subjectUserId, subjectEmail, text,
                outcome, ip);
    }

    public LedgerEntry denied() {
        return new LedgerEntry(actorId, actorEmail, action, documentId, documentName, subjectUserId, subjectEmail, detail,
                Outcome.DENIED, ip);
    }
}
