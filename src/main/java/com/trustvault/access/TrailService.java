package com.trustvault.access;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;

import com.trustvault.common.Actor;
import com.trustvault.common.ForbiddenException;
import com.trustvault.ledger.AuditLedger;
import com.trustvault.ledger.ChainReport;
import com.trustvault.ledger.LedgerAction;
import com.trustvault.ledger.LedgerPage;
import com.trustvault.ledger.LedgerScope;
import com.trustvault.ledger.LedgerView;
import com.trustvault.vault.DocumentRepository;

/**
 * Who may READ which part of the audit trail.
 * <ul>
 *   <li>A document's trail: its owner or an admin (MANAGE).</li>
 *   <li>"My activity": events on documents I own, plus my own actions.</li>
 *   <li>The whole ledger and chain verification: admins only.</li>
 * </ul>
 */
@Service
public class TrailService {

    private final Gatekeeper gatekeeper;
    private final DocumentRepository documents;
    private final AuditLedger ledger;

    public TrailService(Gatekeeper gatekeeper, DocumentRepository documents, AuditLedger ledger) {
        this.gatekeeper = gatekeeper;
        this.documents = documents;
        this.ledger = ledger;
    }

    public LedgerPage documentTrail(Actor actor, String documentId, int page) {
        gatekeeper.require(actor, documentId, Capability.MANAGE);
        return ledger.page(LedgerScope.document(documentId), null, page, 50);
    }

    public LedgerPage myActivity(Actor actor, String action, int page) {
        return ledger.page(myScope(actor), LedgerAction.parseOrNull(action), page, 25);
    }

    public List<LedgerView> recentActivity(Actor actor, int limit) {
        return ledger.recent(myScope(actor), limit);
    }

    public long eventsOnMyDocumentsThisWeek(Actor actor) {
        List<String> owned = documents.findAllIdsOwnedBy(actor.userId());
        return ledger.countSince(LedgerScope.documents(owned), Instant.now().minus(Duration.ofDays(7)));
    }

    public LedgerPage everything(Actor actor, String action, int page) {
        requireAdmin(actor);
        return ledger.page(LedgerScope.all(), LedgerAction.parseOrNull(action), page, 50);
    }

    public ChainReport verify(Actor actor) {
        requireAdmin(actor);
        return ledger.verify();
    }

    private LedgerScope myScope(Actor actor) {
        return LedgerScope.activityOf(documents.findAllIdsOwnedBy(actor.userId()), actor.userId());
    }

    /** Defence in depth: URL security already limits /admin/** to admins. */
    private static void requireAdmin(Actor actor) {
        if (!actor.admin()) {
            throw new ForbiddenException("Only administrators can read the full ledger.");
        }
    }
}
