package com.trustvault.access;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
public class GrantRepository {

    private static final String ACTIVE = GrantStatus.ACTIVE.name();

    private final MongoTemplate mongo;

    public GrantRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public void insert(AccessGrant grant) {
        mongo.insert(grant);
    }

    /** The single ACTIVE grant for this document and grantee, if any. Read fresh on every request. */
    public Optional<AccessGrant> findActive(String documentId, String granteeId) {
        Query q = query(where("documentId").is(documentId).and("granteeId").is(granteeId).and("status").is(ACTIVE));
        return Optional.ofNullable(mongo.findOne(q, AccessGrant.class));
    }

    public List<AccessGrant> findActiveForDocument(String documentId) {
        Query q = query(where("documentId").is(documentId).and("status").is(ACTIVE))
                .with(Sort.by(Sort.Direction.ASC, "grantedAt"));
        return mongo.find(q, AccessGrant.class);
    }

    public List<AccessGrant> findActiveForGrantee(String granteeId) {
        Query q = query(where("granteeId").is(granteeId).and("status").is(ACTIVE))
                .with(Sort.by(Sort.Direction.DESC, "grantedAt"));
        return mongo.find(q, AccessGrant.class);
    }

    public Map<String, Long> countActiveByDocument(Collection<String> documentIds) {
        if (documentIds.isEmpty()) {
            return Map.of();
        }
        Query q = query(where("documentId").in(documentIds).and("status").is(ACTIVE));
        return mongo.find(q, AccessGrant.class).stream()
                .collect(Collectors.groupingBy(AccessGrant::documentId, Collectors.counting()));
    }

    public long countActiveGivenBy(String ownerId) {
        return mongo.count(query(where("ownerId").is(ownerId).and("status").is(ACTIVE)), AccessGrant.class);
    }

    /** Changes the level of a grant that is still ACTIVE. */
    public boolean updateLevel(String grantId, AccessLevel level) {
        Query q = query(where("_id").is(grantId).and("status").is(ACTIVE));
        return mongo.updateFirst(q, new Update().set("level", level.name()), AccessGrant.class)
                .getModifiedCount() == 1;
    }

    /** Revokes one grant that is still ACTIVE. Returns false if it was already revoked. */
    public boolean markRevoked(String grantId, String revokedBy, Instant at) {
        Query q = query(where("_id").is(grantId).and("status").is(ACTIVE));
        Update u = new Update()
                .set("status", GrantStatus.REVOKED.name())
                .set("revokedBy", revokedBy)
                .set("revokedAt", at);
        return mongo.updateFirst(q, u, AccessGrant.class).getModifiedCount() == 1;
    }

    /** Used when a document is deleted: every remaining grant ends at the same moment. */
    public long revokeAllForDocument(String documentId, String revokedBy, Instant at) {
        Query q = query(where("documentId").is(documentId).and("status").is(ACTIVE));
        Update u = new Update()
                .set("status", GrantStatus.REVOKED.name())
                .set("revokedBy", revokedBy)
                .set("revokedAt", at);
        return mongo.updateMulti(q, u, AccessGrant.class).getModifiedCount();
    }
}
