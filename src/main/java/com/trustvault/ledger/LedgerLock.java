package com.trustvault.ledger;

import java.util.concurrent.locks.ReentrantLock;

import org.springframework.stereotype.Component;

/**
 * Serialises ledger appends inside this JVM so two requests never compute the same next
 * sequence number. Across several instances, the unique _id (= seq) index is the backstop
 * and the append is retried.
 */
@Component
public class LedgerLock {

    private final ReentrantLock lock = new ReentrantLock(true);

    public void lock() {
        lock.lock();
    }

    public void unlock() {
        lock.unlock();
    }
}
