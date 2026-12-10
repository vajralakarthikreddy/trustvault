package com.trustvault.common;

/** 409. The request is valid but conflicts with current state (e.g. duplicate account). */
public class ConflictException extends VaultException {

    public ConflictException(String message) {
        super(message);
    }
}
