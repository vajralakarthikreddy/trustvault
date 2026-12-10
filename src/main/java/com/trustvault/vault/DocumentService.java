package com.trustvault.vault;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.trustvault.access.AccessGrant;
import com.trustvault.access.Capability;
import com.trustvault.access.Gatekeeper;
import com.trustvault.access.GrantRepository;
import com.trustvault.access.Permit;
import com.trustvault.access.TrailService;
import com.trustvault.common.Actor;
import com.trustvault.common.Ids;
import com.trustvault.common.NotFoundException;
import com.trustvault.identity.User;
import com.trustvault.identity.UserRepository;
import com.trustvault.ledger.AuditLedger;
import com.trustvault.ledger.LedgerAction;
import com.trustvault.ledger.LedgerEntry;
import com.trustvault.ledger.LedgerTransactions;

/**
 * Upload, list, view, download, delete. Every single-document method begins with
 * {@link Gatekeeper#require} and works only with the document that call returns.
 */
@Service
public class DocumentService {

    private static final DateTimeFormatter STAMP_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private final Gatekeeper gatekeeper;
    private final DocumentRepository documents;
    private final GrantRepository grants;
    private final UserRepository users;
    private final FileStore files;
    private final UploadInspector inspector;
    private final PreviewRenderer previews;
    private final AuditLedger ledger;
    private final LedgerTransactions tx;
    private final TrailService trails;

    public DocumentService(Gatekeeper gatekeeper, DocumentRepository documents, GrantRepository grants,
            UserRepository users, FileStore files, UploadInspector inspector, PreviewRenderer previews,
            AuditLedger ledger, LedgerTransactions tx, TrailService trails) {
        this.gatekeeper = gatekeeper;
        this.documents = documents;
        this.grants = grants;
        this.users = users;
        this.files = files;
        this.inspector = inspector;
        this.previews = previews;
        this.ledger = ledger;
        this.tx = tx;
        this.trails = trails;
    }

    /** New documents are private: no grant exists until the owner shares (requirement: private by default). */
    public VaultDocument upload(Actor actor, MultipartFile file) {
        InspectedUpload upload = inspector.inspect(file);
        String id = Ids.newDocumentId();
        String gridFsId = files.put(id, upload.bytes(), upload.contentType());
        VaultDocument document = new VaultDocument(id, actor.userId(), upload.fileName(), upload.contentType(),
                upload.size(), upload.sha256(), gridFsId, DocumentStatus.ACTIVE, Instant.now(), null);
        try {
            return tx.run(() -> {
                documents.insert(document);
                ledger.append(LedgerEntry.by(actor, LedgerAction.UPLOAD)
                        .document(document.id(), document.fileName())
                        .detail(document.contentType() + ", " + document.sizeBytes() + " bytes, sha256 "
                                + document.sha256().substring(0, 16) + "..."));
                return document;
            });
        } catch (RuntimeException failed) {
            // nothing is left behind if the upload could not be recorded
            documents.removeFailedUpload(id);
            files.deleteQuietly(gridFsId);
            throw failed;
        }
    }

    public List<OwnedDocument> myDocuments(Actor actor) {
        List<VaultDocument> mine = documents.findActiveOwnedBy(actor.userId());
        Map<String, Long> shareCounts = grants.countActiveByDocument(mine.stream().map(VaultDocument::id).toList());
        return mine.stream()
                .map(d -> new OwnedDocument(d, shareCounts.getOrDefault(d.id(), 0L)))
                .toList();
    }

    public List<SharedDocument> sharedWithMe(Actor actor) {
        List<AccessGrant> active = grants.findActiveForGrantee(actor.userId());
        Map<String, VaultDocument> docs = documents
                .findActiveByIds(active.stream().map(AccessGrant::documentId).toList()).stream()
                .collect(Collectors.toMap(VaultDocument::id, Function.identity()));
        Map<String, User> owners = users.findByIds(docs.values().stream().map(VaultDocument::ownerId).toList());
        return active.stream()
                .filter(g -> docs.containsKey(g.documentId()))
                .map(g -> {
                    VaultDocument d = docs.get(g.documentId());
                    User owner = owners.get(d.ownerId());
                    return new SharedDocument(d,
                            owner == null ? "" : owner.displayName(),
                            owner == null ? "" : owner.email(),
                            g.level(), g.grantedAt());
                })
                .sorted(Comparator.comparing(SharedDocument::sharedAt).reversed())
                .toList();
    }

    /** VIEW: a watermarked preview, never the original bytes. Writes exactly one VIEW event. */
    public DocumentView view(Actor actor, String documentId) {
        Permit permit = gatekeeper.require(actor, documentId, Capability.VIEW);
        VaultDocument document = permit.document();
        byte[] bytes = files.read(document.gridFsId());
        String watermark = actor.email() + " · " + STAMP_TIME.format(Instant.now()) + " · VIEW ONLY";
        Preview preview = previews.render(document.contentType(), bytes, watermark);
        User owner = users.findById(document.ownerId()).orElse(null);
        // Recorded before anything is sent. If the ledger write fails, the request fails (fail closed).
        ledger.append(LedgerEntry.by(actor, LedgerAction.VIEW)
                .document(document.id(), document.fileName())
                .detail("as " + permit.relation().label()));
        return new DocumentView(document, permit.relation(), preview,
                owner == null ? "" : owner.displayName(),
                owner == null ? "" : owner.email());
    }

    /** DOWNLOAD: the original bytes, only for the owner or a DOWNLOAD grant. One DOWNLOAD event. */
    public OpenedFile download(Actor actor, String documentId) {
        Permit permit = gatekeeper.require(actor, documentId, Capability.DOWNLOAD);
        VaultDocument document = permit.document();
        InputStream stream;
        try {
            stream = files.open(document.gridFsId());
        } catch (RuntimeException missing) {
            throw new NotFoundException("Document not found.");
        }
        try {
            ledger.append(LedgerEntry.by(actor, LedgerAction.DOWNLOAD)
                    .document(document.id(), document.fileName())
                    .detail("as " + permit.relation().label()));
        } catch (RuntimeException auditFailure) {
            closeQuietly(stream);
            throw auditFailure;
        }
        return new OpenedFile(document, stream);
    }

    /** Owner or admin only. Soft-deletes the metadata, ends every grant, then removes the bytes. */
    public void delete(Actor actor, String documentId) {
        Permit permit = gatekeeper.require(actor, documentId, Capability.MANAGE);
        VaultDocument document = permit.document();
        tx.runVoid(() -> {
            Instant now = Instant.now();
            if (!documents.markDeleted(document.id(), now)) {
                throw new NotFoundException("Document not found.");
            }
            long closed = grants.revokeAllForDocument(document.id(), actor.userId(), now);
            ledger.append(LedgerEntry.by(actor, LedgerAction.DELETE)
                    .document(document.id(), document.fileName())
                    .detail("deleted; " + closed + " active grant(s) ended"));
        });
        files.deleteQuietly(document.gridFsId());
    }

    public Overview overview(Actor actor) {
        return new Overview(
                documents.countActiveOwnedBy(actor.userId()),
                sharedWithMe(actor).size(),
                grants.countActiveGivenBy(actor.userId()),
                trails.eventsOnMyDocumentsThisWeek(actor));
    }

    private static void closeQuietly(InputStream stream) {
        try {
            stream.close();
        } catch (IOException | RuntimeException ignored) {
            // nothing useful to do
        }
    }
}
