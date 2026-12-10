package com.trustvault.access;

import com.trustvault.common.NotFoundException;

/**
 * The actor may manage the document, but the named person has no active grant on it.
 * A separate type so the UI can show a friendly message for this case only, while a
 * document-level "not found" from the Gatekeeper still becomes a real 404.
 */
public class GrantNotFoundException extends NotFoundException {

    public GrantNotFoundException(String message) {
        super(message);
    }
}
