package com.trustvault.common;

/** 403. The actor legitimately knows the document exists but lacks the capability asked for. */
public class ForbiddenException extends VaultException {

    public ForbiddenException(String message) {
        super(message);
    }
}
