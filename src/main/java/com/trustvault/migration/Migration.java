package com.trustvault.migration;

/** A versioned, run-once change to the database. Applied in version order by {@link MigrationRunner}. */
public interface Migration {

    /** Sortable version, e.g. "V001". Never change it once deployed. */
    String version();

    String description();

    /** Must be safe to run again if the app crashes half-way (idempotent). */
    void apply();
}
