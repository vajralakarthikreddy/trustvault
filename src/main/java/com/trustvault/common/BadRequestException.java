package com.trustvault.common;

/** 400. Invalid input, such as a disallowed file type or an unknown email. */
public class BadRequestException extends VaultException {

    public BadRequestException(String message) {
        super(message);
    }
}
