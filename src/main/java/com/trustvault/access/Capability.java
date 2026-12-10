package com.trustvault.access;

/** What an actor wants to do with a document. */
public enum Capability {
    /** See a watermarked preview and metadata. */
    VIEW,
    /** Receive the original bytes. */
    DOWNLOAD,
    /** Share, revoke, delete, and read the document's audit trail. */
    MANAGE
}
