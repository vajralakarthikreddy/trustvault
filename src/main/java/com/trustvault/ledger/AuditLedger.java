package com.trustvault.ledger;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.trustvault.common.Text;

/**
 * The append-only audit trail (guarantee G5).
 *
 * <ul>
 *   <li>This is the ONLY class that touches the {@code ledger_events} collection.</li>
 *   <li>It only ever INSERTS. There is no update, delete or save method, and ArchitectureTest
 *       fails the build if one is ever added. No HTTP route can change an event.</li>
 *   <li>Each event stores seq (as _id, so it is unique), a server timestamp, who, what,
 *       which document, the previous event's MAC and its own MAC. {@link #verify()} recomputes
 *       the whole chain and reports the first event that was altered, removed or reordered.</li>
 * </ul>
 */
@Service
public class AuditLedger {

    static final String COLLECTION = "ledger_events";

    private static final Logger log = LoggerFactory.getLogger(AuditLedger.class);
    private static final int VERIFY_BATCH = 500;

    private final MongoTemplate mongo;
    private final LedgerMac mac;
    private final LedgerLock lock;

    public AuditLedger(MongoTemplate mongo, LedgerMac mac, LedgerLock lock) {
        this.mongo = mongo;
        this.mac = mac;
        this.lock = lock;
    }

    // ------------------------------------------------------------------ writing

    /**
     * Appends exactly one event. Callers invoke this once, at the point where the decision
     * is made. If it throws, the caller's action fails too (fail closed).
     */
    public LedgerView append(LedgerEntry entry) {
        lock.lock();
        try {
            for (int attempt = 1; ; attempt++) {
                try {
                    return appendOnce(entry);
                } catch (DuplicateKeyException seqTaken) {
                    // Another instance took this seq. Inside a transaction the whole unit is retried
                    // by LedgerTransactions; outside one we can simply recompute and try again.
                    if (TransactionSynchronizationManager.isActualTransactionActive() || attempt >= 3) {
                        throw seqTaken;
                    }
                    log.warn("Ledger sequence collision, retrying append (attempt {})", attempt);
                }
            }
        } finally {
            lock.unlock();
        }
    }

    /** Creates event #0 if the ledger is empty. Called by migration V002 and on first append. */
    public void ensureGenesis() {
        lock.lock();
        try {
            if (head() == null) {
                insertGenesis();
            }
        } finally {
            lock.unlock();
        }
    }

    private LedgerView appendOnce(LedgerEntry e) {
        Document head = head();
        if (head == null) {
            head = insertGenesis();
        }
        long seq = seqOf(head) + 1;
        String prevMac = head.getString("mac");
        // Mongo stores milliseconds, so the MAC must be computed over the millisecond value too.
        Instant at = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Document event = buildEvent(seq, at,
                limit(e.actorId(), 40),
                limit(e.actorEmail(), 254),
                e.action().name(),
                limit(e.documentId(), 40),
                limit(e.documentName(), 120),
                limit(e.subjectUserId(), 40),
                limit(e.subjectEmail(), 254),
                limit(e.detail(), 300),
                e.outcome().name(),
                limit(e.ip(), 64),
                prevMac);
        mongo.insert(event, COLLECTION);
        return toView(event);
    }

    private Document insertGenesis() {
        Instant at = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Document genesis = buildEvent(0L, at, null, "system", LedgerAction.GENESIS.name(), null, null, null, null,
                "ledger created", Outcome.ALLOWED.name(), null, LedgerMac.GENESIS_PREV);
        mongo.insert(genesis, COLLECTION);
        log.info("Audit ledger genesis event created");
        return genesis;
    }

    private Document buildEvent(long seq, Instant at, String actorId, String actorEmail, String action,
            String documentId, String documentName, String subjectUserId, String subjectEmail, String detail,
            String outcome, String ip, String prevMac) {
        String canonical = LedgerMac.canonical(seq, at.toEpochMilli(), actorId, actorEmail, action, documentId,
                documentName, subjectUserId, subjectEmail, detail, outcome, ip, prevMac);
        return new Document("_id", seq)
                .append("at", Date.from(at))
                .append("actorId", actorId)
                .append("actorEmail", actorEmail)
                .append("action", action)
                .append("documentId", documentId)
                .append("documentName", documentName)
                .append("subjectUserId", subjectUserId)
                .append("subjectEmail", subjectEmail)
                .append("detail", detail)
                .append("outcome", outcome)
                .append("ip", ip)
                .append("prevMac", prevMac)
                .append("mac", mac.sign(canonical));
    }

    // ------------------------------------------------------------------ verifying

    /** Walks the ledger from #0 and recomputes every MAC. */
    public ChainReport verify() {
        long expectedSeq = 0;
        String expectedPrev = LedgerMac.GENESIS_PREV;
        long checked = 0;
        long last = -1;
        String headMac = null;
        while (true) {
            Query batchQuery = new Query(Criteria.where("_id").gt(last))
                    .with(Sort.by(Sort.Direction.ASC, "_id"))
                    .limit(VERIFY_BATCH);
            List<Document> batch = mongo.find(batchQuery, Document.class, COLLECTION);
            if (batch.isEmpty()) {
                break;
            }
            for (Document d : batch) {
                long seq = seqOf(d);
                if (seq != expectedSeq) {
                    return broken(checked, expectedSeq,
                            "event #" + expectedSeq + " is missing (next stored event is #" + seq + ")");
                }
                if (!expectedPrev.equals(d.getString("prevMac"))) {
                    return broken(checked, seq, "event #" + seq + " does not link to event #" + (seq - 1));
                }
                String recomputed = mac.sign(canonicalOf(d));
                if (!recomputed.equals(d.getString("mac"))) {
                    return broken(checked, seq, "event #" + seq + " was altered after it was written");
                }
                expectedPrev = d.getString("mac");
                headMac = expectedPrev;
                expectedSeq++;
                checked++;
                last = seq;
            }
        }
        return new ChainReport(true, checked, null, null, last, headMac, Instant.now());
    }

    private static ChainReport broken(long checked, long seq, String problem) {
        return new ChainReport(false, checked, seq, problem, -1, null, Instant.now());
    }

    private static String canonicalOf(Document d) {
        Date at = d.getDate("at");
        return LedgerMac.canonical(seqOf(d), at == null ? -1 : at.getTime(),
                d.getString("actorId"),
                d.getString("actorEmail"),
                d.getString("action"),
                d.getString("documentId"),
                d.getString("documentName"),
                d.getString("subjectUserId"),
                d.getString("subjectEmail"),
                d.getString("detail"),
                d.getString("outcome"),
                d.getString("ip"),
                d.getString("prevMac"));
    }

    // ------------------------------------------------------------------ reading

    /** Newest first. The caller must already have authorized the reader for this scope. */
    public LedgerPage page(LedgerScope scope, LedgerAction actionFilter, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 200);
        Criteria criteria = criteria(scope, actionFilter, null);
        Query query = criteria == null ? new Query() : Query.query(criteria);
        long total = mongo.count(query, COLLECTION);
        query.with(Sort.by(Sort.Direction.DESC, "_id"))
                .skip((long) safePage * safeSize)
                .limit(safeSize);
        List<LedgerView> items = mongo.find(query, Document.class, COLLECTION).stream()
                .map(AuditLedger::toView)
                .toList();
        return new LedgerPage(items, safePage, safeSize, total);
    }

    public List<LedgerView> recent(LedgerScope scope, int limit) {
        return page(scope, null, 0, limit).items();
    }

    public long countSince(LedgerScope scope, Instant since) {
        Criteria criteria = criteria(scope, null, since);
        Query query = criteria == null ? new Query() : Query.query(criteria);
        return mongo.count(query, COLLECTION);
    }

    public long count(LedgerScope scope, LedgerAction action) {
        Criteria criteria = criteria(scope, action, null);
        Query query = criteria == null ? new Query() : Query.query(criteria);
        return mongo.count(query, COLLECTION);
    }

    private static Criteria criteria(LedgerScope scope, LedgerAction action, Instant since) {
        List<Criteria> parts = new ArrayList<>();
        if (!scope.everything()) {
            List<Criteria> any = new ArrayList<>();
            if (!scope.documentIds().isEmpty()) {
                any.add(Criteria.where("documentId").in(scope.documentIds()));
            }
            if (scope.actorId() != null) {
                any.add(Criteria.where("actorId").is(scope.actorId()));
            }
            if (any.isEmpty()) {
                // nothing is in scope: seq is never negative, so this matches no event
                any.add(Criteria.where("_id").lt(0L));
            }
            parts.add(any.size() == 1 ? any.get(0) : new Criteria().orOperator(any));
        }
        if (action != null) {
            parts.add(Criteria.where("action").is(action.name()));
        }
        if (since != null) {
            parts.add(Criteria.where("at").gte(Date.from(since)));
        }
        if (parts.isEmpty()) {
            return null;
        }
        return parts.size() == 1 ? parts.get(0) : new Criteria().andOperator(parts);
    }

    private Document head() {
        Query newest = new Query().with(Sort.by(Sort.Direction.DESC, "_id")).limit(1);
        return mongo.findOne(newest, Document.class, COLLECTION);
    }

    private static long seqOf(Document d) {
        return ((Number) d.get("_id")).longValue();
    }

    private static String limit(String value, int max) {
        return value == null ? null : Text.clean(value, max);
    }

    private static LedgerView toView(Document d) {
        Date at = d.getDate("at");
        return new LedgerView(
                seqOf(d),
                at == null ? null : at.toInstant(),
                d.getString("actorId"),
                d.getString("actorEmail"),
                d.getString("action"),
                d.getString("documentId"),
                d.getString("documentName"),
                d.getString("subjectUserId"),
                d.getString("subjectEmail"),
                d.getString("detail"),
                d.getString("outcome"),
                d.getString("ip"),
                d.getString("prevMac"),
                d.getString("mac"));
    }
}
