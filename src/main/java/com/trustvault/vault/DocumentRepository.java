package com.trustvault.vault;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
public class DocumentRepository {

    private final MongoTemplate mongo;

    public DocumentRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public void insert(VaultDocument document) {
        mongo.insert(document);
    }

    /**
     * Loads one ACTIVE document by id with NO permission check.
     * Only the Gatekeeper may call this (ArchitectureTest enforces it).
     */
    public Optional<VaultDocument> findActive(String id) {
        Query q = query(where("_id").is(id).and("status").is(DocumentStatus.ACTIVE.name()));
        return Optional.ofNullable(mongo.findOne(q, VaultDocument.class));
    }

    public List<VaultDocument> findActiveOwnedBy(String ownerId) {
        Query q = query(where("ownerId").is(ownerId).and("status").is(DocumentStatus.ACTIVE.name()))
                .with(Sort.by(Sort.Direction.DESC, "createdAt"));
        return mongo.find(q, VaultDocument.class);
    }

    /** Ids of every document the user ever owned, including deleted ones (for their activity log). */
    public List<String> findAllIdsOwnedBy(String ownerId) {
        return mongo.find(query(where("ownerId").is(ownerId)), VaultDocument.class).stream()
                .map(VaultDocument::id)
                .toList();
    }

    public List<VaultDocument> findActiveByIds(Collection<String> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return mongo.find(query(where("_id").in(ids).and("status").is(DocumentStatus.ACTIVE.name())),
                VaultDocument.class);
    }

    public long countActiveOwnedBy(String ownerId) {
        return mongo.count(query(where("ownerId").is(ownerId).and("status").is(DocumentStatus.ACTIVE.name())),
                VaultDocument.class);
    }

    /** Soft delete. Returns false if the document was not ACTIVE any more (e.g. a concurrent delete). */
    public boolean markDeleted(String id, Instant at) {
        Query q = query(where("_id").is(id).and("status").is(DocumentStatus.ACTIVE.name()));
        Update u = new Update().set("status", DocumentStatus.DELETED.name()).set("deletedAt", at);
        return mongo.updateFirst(q, u, VaultDocument.class).getModifiedCount() == 1;
    }

    /** Removes the metadata of an upload whose ledger write failed (cleanup only). */
    public void removeFailedUpload(String id) {
        mongo.remove(query(where("_id").is(id)), VaultDocument.class);
    }
}
