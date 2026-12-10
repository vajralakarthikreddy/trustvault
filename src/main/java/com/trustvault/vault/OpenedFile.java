package com.trustvault.vault;

import java.io.InputStream;

/** An authorized, already-audited download. The caller must close the stream. */
public record OpenedFile(VaultDocument document, InputStream stream) {
}
