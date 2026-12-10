package com.trustvault.access;

import java.time.Instant;

/** One person who currently has access to a document, for the owner's "Manage access" page. */
public record GrantRow(String granteeId, String granteeName, String granteeEmail, AccessLevel level,
        Instant grantedAt) {
}
