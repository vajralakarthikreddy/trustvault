package com.trustvault.ledger;

/** Every security-relevant action recorded in the ledger. */
public enum LedgerAction {
    GENESIS,
    USER_REGISTERED,
    LOGIN_SUCCESS,
    LOGIN_FAILURE,
    LOGOUT,
    UPLOAD,
    SHARE,
    SHARE_UPDATED,
    REVOKE,
    VIEW,
    DOWNLOAD,
    DELETE,
    ACCESS_DENIED;

    /** Parses a filter value from a query string; unknown values mean "no filter". */
    public static LedgerAction parseOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LedgerAction.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
