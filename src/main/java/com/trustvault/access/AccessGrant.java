package com.trustvault.access;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * "Owner X lets grantee Y VIEW or DOWNLOAD document D." Revoking never deletes the record:
 * the status becomes REVOKED, which the Gatekeeper treats exactly like "no grant".
 * A partial unique index allows at most one ACTIVE grant per (document, grantee).
 */
@Document("grants")
public record AccessGrant(
        @Id String id,
        String documentId,
        String ownerId,
        String granteeId,
        AccessLevel level,
        GrantStatus status,
        String grantedBy,
        Instant grantedAt,
        String revokedBy,
        Instant revokedAt) {
}
