package com.trustvault.access;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.trustvault.common.Actor;
import com.trustvault.common.BadRequestException;
import com.trustvault.common.ConflictException;
import com.trustvault.common.Ids;
import com.trustvault.common.Text;
import com.trustvault.identity.User;
import com.trustvault.identity.UserRepository;
import com.trustvault.ledger.AuditLedger;
import com.trustvault.ledger.LedgerAction;
import com.trustvault.ledger.LedgerEntry;
import com.trustvault.ledger.LedgerTransactions;
import com.trustvault.vault.VaultDocument;

/** Share, change level, revoke (G2, G3, G4). Every method starts with a MANAGE check. */
@Service
public class SharingService {

    private final Gatekeeper gatekeeper;
    private final GrantRepository grants;
    private final UserRepository users;
    private final AuditLedger ledger;
    private final LedgerTransactions tx;

    public SharingService(Gatekeeper gatekeeper, GrantRepository grants, UserRepository users, AuditLedger ledger,
            LedgerTransactions tx) {
        this.gatekeeper = gatekeeper;
        this.grants = grants;
        this.users = users;
        this.ledger = ledger;
        this.tx = tx;
    }

    public ManageView manage(Actor actor, String documentId) {
        Permit permit = gatekeeper.require(actor, documentId, Capability.MANAGE);
        return new ManageView(permit.document(), permit.relation(), rows(permit.document()));
    }

    public List<GrantRow> grants(Actor actor, String documentId) {
        Permit permit = gatekeeper.require(actor, documentId, Capability.MANAGE);
        return rows(permit.document());
    }

    public ShareOutcome share(Actor actor, String documentId, String granteeEmail, AccessLevel level) {
        // AUTHZ: only the owner (or an admin) may change who has access (G4).
        Permit permit = gatekeeper.require(actor, documentId, Capability.MANAGE);
        VaultDocument document = permit.document();
        if (level == null) {
            throw new BadRequestException("Choose VIEW or DOWNLOAD.");
        }
        String email = Text.email(granteeEmail);
        if (email.isBlank()) {
            throw new BadRequestException("Enter the email of the person to share with.");
        }
        User grantee = users.findByEmail(email)
                .orElseThrow(() -> new BadRequestException("No TrustVault account uses that email."));
        if (grantee.id().equals(document.ownerId())) {
            throw new BadRequestException("The owner already has full access.");
        }
        // AUTHZ: an admin cannot grant themselves content access (no privilege escalation, T24).
        if (grantee.id().equals(actor.userId())) {
            throw new BadRequestException("You cannot share a document with yourself.");
        }

        try {
            return tx.run(() -> {
                Optional<AccessGrant> existing = grants.findActive(document.id(), grantee.id());
                if (existing.isPresent()) {
                    AccessLevel before = existing.get().level();
                    if (before == level) {
                        throw new ConflictException(grantee.email() + " already has " + level + " access.");
                    }
                    grants.updateLevel(existing.get().id(), level);
                    ledger.append(LedgerEntry.by(actor, LedgerAction.SHARE_UPDATED)
                            .document(document.id(), document.fileName())
                            .subject(grantee.id(), grantee.email())
                            .detail(before + " -> " + level));
                    return new ShareOutcome(grantee.id(), grantee.email(), level, true);
                }
                grants.insert(new AccessGrant(Ids.newGrantId(), document.id(), document.ownerId(), grantee.id(),
                        level, GrantStatus.ACTIVE, actor.userId(), Instant.now(), null, null));
                ledger.append(LedgerEntry.by(actor, LedgerAction.SHARE)
                        .document(document.id(), document.fileName())
                        .subject(grantee.id(), grantee.email())
                        .detail("level " + level));
                return new ShareOutcome(grantee.id(), grantee.email(), level, false);
            });
        } catch (DuplicateKeyException concurrentShare) {
            throw new ConflictException(grantee.email() + " was just given access by another request.");
        }
    }

    public void revoke(Actor actor, String documentId, String granteeUserId) {
        // AUTHZ: MANAGE on THIS document first. The grant is then looked up by
        // (this document, this grantee), never by a bare grant id, so nobody can revoke
        // or touch a grant on someone else's document (grant IDOR, T06).
        Permit permit = gatekeeper.require(actor, documentId, Capability.MANAGE);
        VaultDocument document = permit.document();
        if (!Ids.isUserId(granteeUserId)) {
            throw new GrantNotFoundException("That person does not have access to this document.");
        }
        tx.runVoid(() -> {
            AccessGrant grant = grants.findActive(document.id(), granteeUserId)
                    .orElseThrow(() -> new GrantNotFoundException("That person does not have access to this document."));
            if (!grants.markRevoked(grant.id(), actor.userId(), Instant.now())) {
                throw new GrantNotFoundException("That access was already revoked.");
            }
            String granteeEmail = users.findById(granteeUserId).map(User::email).orElse(null);
            ledger.append(LedgerEntry.by(actor, LedgerAction.REVOKE)
                    .document(document.id(), document.fileName())
                    .subject(granteeUserId, granteeEmail)
                    .detail("removed " + grant.level() + " access"));
        });
    }

    private List<GrantRow> rows(VaultDocument document) {
        List<AccessGrant> active = grants.findActiveForDocument(document.id());
        Map<String, User> people = users.findByIds(active.stream().map(AccessGrant::granteeId).toList());
        return active.stream()
                .map(g -> {
                    User u = people.get(g.granteeId());
                    return new GrantRow(g.granteeId(),
                            u == null ? "(deleted account)" : u.displayName(),
                            u == null ? "" : u.email(),
                            g.level(), g.grantedAt());
                })
                .toList();
    }
}
