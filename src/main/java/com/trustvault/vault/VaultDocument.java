package com.trustvault.vault;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Metadata of an uploaded file. The bytes live in GridFS (gridFsId), which is never exposed.
 * A deleted document keeps its metadata (status DELETED) so ledger entries still make sense.
 */
@Document("documents")
public record VaultDocument(
        @Id String id,
        String ownerId,
        String fileName,
        String contentType,
        long sizeBytes,
        String sha256,
        String gridFsId,
        DocumentStatus status,
        Instant createdAt,
        Instant deletedAt) {
}
