package com.trustvault.access;

public record ShareOutcome(String granteeId, String granteeEmail, AccessLevel level, boolean updated) {
}
