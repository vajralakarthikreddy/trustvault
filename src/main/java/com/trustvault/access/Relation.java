package com.trustvault.access;

/** How the actor is related to a document once the Gatekeeper has allowed a request. */
public enum Relation {
    OWNER("Owner"),
    ADMIN("Admin"),
    GRANTEE_DOWNLOAD("Can download"),
    GRANTEE_VIEW("View only");

    private final String label;

    Relation(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean canDownload() {
        return this == OWNER || this == GRANTEE_DOWNLOAD;
    }

    public boolean canManage() {
        return this == OWNER || this == ADMIN;
    }

    public boolean isOwner() {
        return this == OWNER;
    }

    public boolean isViewOnly() {
        return this == GRANTEE_VIEW;
    }
}
