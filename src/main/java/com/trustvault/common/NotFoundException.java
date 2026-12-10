package com.trustvault.common;

/**
 * 404. Used both for "does not exist" and for "exists but you have no relationship to it",
 * so a stranger cannot learn whether a document id is real.
 */
public class NotFoundException extends VaultException {

    public NotFoundException() {
        super("Not found.");
    }

    public NotFoundException(String message) {
        super(message);
    }
}
