package com.trustvault.ledger;

import java.util.function.Supplier;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.trustvault.config.VaultProperties;

/**
 * Runs "change state + write its ledger event" as one unit, so that an action never happens
 * without its audit entry and an audit entry never exists for an action that did not happen.
 *
 * With tv.transactions=true (MongoDB Atlas / any replica set) the unit is a real MongoDB
 * multi-document transaction. With false (a local standalone mongod, or the embedded test
 * database) the writes run in order, with the ledger write last.
 */
@Component
public class LedgerTransactions {

    private final LedgerLock lock;
    private final TransactionTemplate template;
    private final boolean enabled;

    public LedgerTransactions(LedgerLock lock, MongoTransactionManager transactionManager, VaultProperties props) {
        this.lock = lock;
        this.template = new TransactionTemplate(transactionManager);
        this.enabled = props.transactions();
    }

    public <T> T run(Supplier<T> work) {
        for (int attempt = 1; ; attempt++) {
            // Holding the ledger lock for the whole unit means no other append in this JVM
            // can read a stale chain head while our transaction is still uncommitted.
            lock.lock();
            try {
                return enabled ? template.execute(status -> work.get()) : work.get();
            } catch (DuplicateKeyException | TransientDataAccessException e) {
                if (attempt >= 3 || !isLedgerRace(e)) {
                    throw e;
                }
            } finally {
                lock.unlock();
            }
        }
    }

    public void runVoid(Runnable work) {
        run(() -> {
            work.run();
            return null;
        });
    }

    private static boolean isLedgerRace(RuntimeException e) {
        return e instanceof TransientDataAccessException
                || String.valueOf(e.getMessage()).contains(AuditLedger.COLLECTION);
    }
}
