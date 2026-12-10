package com.trustvault.access;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.trustvault.common.Actor;
import com.trustvault.common.ForbiddenException;
import com.trustvault.common.Ids;
import com.trustvault.common.NotFoundException;
import com.trustvault.common.VaultException;
import com.trustvault.ledger.AuditLedger;
import com.trustvault.ledger.LedgerAction;
import com.trustvault.ledger.LedgerEntry;
import com.trustvault.vault.DocumentRepository;
import com.trustvault.vault.VaultDocument;

/**
 * THE authorization decision for every document request: G1, G2, G3, G4.
 *
 * Every UI page and every API endpoint that touches a document calls {@link #require}
 * first, and uses the document it returns. Nothing else loads a document for a user
 * (ArchitectureTest checks this).
 *
 * <pre>
 *                         VIEW   DOWNLOAD   MANAGE (share/revoke/delete/trail)
 *   owner                 yes    yes        yes
 *   ACTIVE DOWNLOAD grant yes    yes        403
 *   ACTIVE VIEW grant     yes    403        403
 *   admin, no grant       403    403        yes   (least privilege: no content)
 *   anyone else           404    404        404   (same as "does not exist")
 *   revoked grant         404    404        404
 *   deleted document      404    404        404
 * </pre>
 */
@Service
public class Gatekeeper {

    private static final Logger log = LoggerFactory.getLogger(Gatekeeper.class);

    private final DocumentRepository documents;
    private final GrantRepository grants;
    private final AuditLedger ledger;

    public Gatekeeper(DocumentRepository documents, GrantRepository grants, AuditLedger ledger) {
        this.documents = documents;
        this.grants = grants;
        this.ledger = ledger;
    }

    public Permit require(Actor actor, String documentId, Capability wanted) {
        // AUTHZ: an id that is not even well-formed never reaches the database.
        if (!Ids.isDocumentId(documentId)) {
            throw deny(actor, null, null, wanted, "malformed document id", false);
        }

        // AUTHZ: read the document fresh on every request. Nothing about access is cached,
        // so a revoke or delete takes effect on the very next request (G2).
        VaultDocument document = documents.findActive(documentId).orElse(null);
        if (document == null) {
            throw deny(actor, documentId, null, wanted, "no such active document", false);
        }

        // AUTHZ: the owner may do everything with their own document.
        if (document.ownerId().equals(actor.userId())) {
            return new Permit(document, Relation.OWNER);
        }

        // AUTHZ: an admin may manage any document (share, revoke, delete, read its trail)
        // but does NOT get to read its contents without a grant (least privilege).
        if (wanted == Capability.MANAGE && actor.admin()) {
            return new Permit(document, Relation.ADMIN);
        }

        // AUTHZ: everyone else needs an ACTIVE grant for exactly this document and this user.
        Optional<AccessGrant> grant = grants.findActive(document.id(), actor.userId());
        if (grant.isEmpty()) {
            // A stranger gets the same 404 as for a missing document, so ids cannot be probed.
            // An admin can manage the document, so admitting it exists (403) leaks nothing.
            throw deny(actor, documentId, document, wanted, "no active grant", actor.admin());
        }

        AccessLevel level = grant.get().level();
        Relation relation = level == AccessLevel.DOWNLOAD ? Relation.GRANTEE_DOWNLOAD : Relation.GRANTEE_VIEW;
        return switch (wanted) {
            // AUTHZ: any active grant allows viewing the watermarked preview.
            case VIEW -> new Permit(document, relation);
            // AUTHZ: original bytes only with a DOWNLOAD grant (G3).
            case DOWNLOAD -> {
                if (level == AccessLevel.DOWNLOAD) {
                    yield new Permit(document, relation);
                }
                throw deny(actor, documentId, document, wanted, "grant is VIEW only", true);
            }
            // AUTHZ: grantees can never share, revoke or delete (G4).
            case MANAGE -> throw deny(actor, documentId, document, wanted, "only the owner can manage", true);
        };
    }

    /**
     * Records exactly one ACCESS_DENIED event, then returns the exception for the caller to throw.
     * If even the audit write fails, the request is still refused.
     */
    private VaultException deny(Actor actor, String documentId, VaultDocument document, Capability wanted,
            String reason, boolean actorKnowsItExists) {
        try {
            ledger.append(LedgerEntry.by(actor, LedgerAction.ACCESS_DENIED)
                    .document(documentId, document == null ? null : document.fileName())
                    .detail("wanted " + wanted + ": " + reason)
                    .denied());
        } catch (RuntimeException auditFailure) {
            log.error("Could not record ACCESS_DENIED for {} on {}: {}", actor.userId(), documentId,
                    auditFailure.getMessage());
        }
        return actorKnowsItExists
                ? new ForbiddenException("You do not have permission to do that with this document.")
                : new NotFoundException("Document not found.");
    }
}
