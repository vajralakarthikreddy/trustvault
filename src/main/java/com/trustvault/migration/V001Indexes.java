package com.trustvault.migration;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;

/**
 * Indexes that enforce rules in the database itself, not only in Java:
 * one account per email, and at most one ACTIVE grant per (document, grantee).
 * (createIndex is a no-op if the same index already exists.)
 */
@Component
public class V001Indexes implements Migration {

    private final MongoTemplate mongo;

    public V001Indexes(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public String version() {
        return "V001";
    }

    @Override
    public String description() {
        return "unique and lookup indexes for users, documents, grants and ledger";
    }

    @Override
    public void apply() {
        mongo.getCollection("users").createIndex(Indexes.ascending("email"),
                new IndexOptions().unique(true).name("ux_users_email"));

        mongo.getCollection("documents").createIndex(
                Indexes.compoundIndex(Indexes.ascending("ownerId"), Indexes.ascending("status")),
                new IndexOptions().name("ix_documents_owner_status"));

        mongo.getCollection("grants").createIndex(
                Indexes.compoundIndex(Indexes.ascending("documentId"), Indexes.ascending("granteeId")),
                new IndexOptions().unique(true)
                        .partialFilterExpression(Filters.eq("status", "ACTIVE"))
                        .name("ux_grants_one_active_per_grantee"));
        mongo.getCollection("grants").createIndex(
                Indexes.compoundIndex(Indexes.ascending("granteeId"), Indexes.ascending("status")),
                new IndexOptions().name("ix_grants_grantee_status"));
        mongo.getCollection("grants").createIndex(
                Indexes.compoundIndex(Indexes.ascending("ownerId"), Indexes.ascending("status")),
                new IndexOptions().name("ix_grants_owner_status"));

        // ledger_events uses seq as _id, which is unique by definition
        mongo.getCollection("ledger_events").createIndex(Indexes.ascending("documentId"),
                new IndexOptions().name("ix_ledger_document"));
        mongo.getCollection("ledger_events").createIndex(Indexes.ascending("actorId"),
                new IndexOptions().name("ix_ledger_actor"));
        mongo.getCollection("ledger_events").createIndex(Indexes.ascending("action"),
                new IndexOptions().name("ix_ledger_action"));
    }
}
