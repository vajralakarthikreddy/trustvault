package com.trustvault.web.api;

import java.time.Instant;
import java.util.List;

import com.trustvault.access.GrantRow;
import com.trustvault.access.ShareOutcome;
import com.trustvault.ledger.ChainReport;
import com.trustvault.ledger.LedgerPage;
import com.trustvault.ledger.LedgerView;
import com.trustvault.vault.DocumentView;
import com.trustvault.vault.OwnedDocument;
import com.trustvault.vault.SharedDocument;
import com.trustvault.vault.VaultDocument;

/**
 * JSON shapes for the API. Internal fields (GridFS id, password hashes, owner ids
 * of other people's documents) are never part of these records.
 */
public final class ApiDtos {

    private ApiDtos() {
    }

    public record DocumentDto(String id, String fileName, String contentType, long sizeBytes, String sha256,
            Instant createdAt, long sharedWith) {

        static DocumentDto of(VaultDocument d, long sharedWith) {
            return new DocumentDto(d.id(), d.fileName(), d.contentType(), d.sizeBytes(), d.sha256(), d.createdAt(),
                    sharedWith);
        }

        static DocumentDto ofRow(OwnedDocument row) {
            return of(row.document(), row.sharedWith());
        }
    }

    public record SharedDto(String id, String fileName, String contentType, long sizeBytes, String ownerName,
            String ownerEmail, String yourLevel, Instant sharedAt) {

        static SharedDto of(SharedDocument s) {
            VaultDocument d = s.document();
            return new SharedDto(d.id(), d.fileName(), d.contentType(), d.sizeBytes(), s.ownerName(), s.ownerEmail(),
                    s.level().name(), s.sharedAt());
        }
    }

    public record ViewDto(String id, String fileName, String contentType, long sizeBytes, String yourAccess,
            boolean canDownload, String ownerName, String previewKind, List<String> previewImages, String previewText,
            String note) {

        static ViewDto of(DocumentView v) {
            VaultDocument d = v.document();
            return new ViewDto(d.id(), d.fileName(), d.contentType(), d.sizeBytes(), v.relation().name(),
                    v.relation().canDownload(), v.ownerName(), v.preview().kind().name(), v.preview().images(),
                    v.preview().text(), v.preview().note());
        }
    }

    public record GrantDto(String userId, String name, String email, String level, Instant grantedAt) {

        static GrantDto of(GrantRow g) {
            return new GrantDto(g.granteeId(), g.granteeName(), g.granteeEmail(), g.level().name(), g.grantedAt());
        }
    }

    /** Body of POST /api/documents/{docId}/grants. Plain strings only: no nested objects are accepted. */
    public record ShareRequest(String email, String level) {
    }

    public record ShareResponse(String userId, String email, String level, boolean updated) {

        static ShareResponse of(ShareOutcome o) {
            return new ShareResponse(o.granteeId(), o.granteeEmail(), o.level().name(), o.updated());
        }
    }

    public record EventDto(long seq, Instant at, String actorEmail, String action, String documentId,
            String documentName, String subjectEmail, String detail, String outcome, String mac) {

        static EventDto of(LedgerView e) {
            return new EventDto(e.seq(), e.at(), e.actorEmail(), e.action(), e.documentId(), e.documentName(),
                    e.subjectEmail(), e.detail(), e.outcome(), e.mac());
        }
    }

    public record EventPage(List<EventDto> items, int page, int totalPages, long total) {

        static EventPage of(LedgerPage p) {
            return new EventPage(p.items().stream().map(EventDto::of).toList(), p.page(), p.totalPages(), p.total());
        }
    }

    public record ChainDto(boolean intact, long eventsChecked, Long brokenAtSeq, String problem, long headSeq,
            String headMac, Instant checkedAt) {

        static ChainDto of(ChainReport r) {
            return new ChainDto(r.intact(), r.eventsChecked(), r.brokenAtSeq(), r.problem(), r.headSeq(), r.headMac(),
                    r.checkedAt());
        }
    }

    public record MeDto(String id, String email, String displayName, String role) {
    }

    public record CsrfDto(String headerName, String parameterName, String token) {
    }

    public record ErrorDto(String error, String message) {
    }
}
