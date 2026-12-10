package com.trustvault.common;

/**
 * Base for expected, user-facing failures. Messages are written to be safe to show
 * to the user: they never contain stack traces, queries or internal ids.
 */
public abstract class VaultException extends RuntimeException {

    protected VaultException(String message) {
        super(message);
    }
}
