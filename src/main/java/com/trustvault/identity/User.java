package com.trustvault.identity;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import com.trustvault.common.Role;

/** A TrustVault account. The password is only ever stored as a BCrypt hash. */
@Document("users")
public record User(
        @Id String id,
        String email,
        String displayName,
        String passwordHash,
        Role role,
        Instant createdAt) {
}
