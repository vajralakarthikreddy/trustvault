package com.trustvault.migration;

import org.springframework.stereotype.Component;

import com.trustvault.ledger.AuditLedger;

/** Writes event #0 of the audit ledger, the anchor of the MAC chain. */
@Component
public class V002LedgerGenesis implements Migration {

    private final AuditLedger ledger;

    public V002LedgerGenesis(AuditLedger ledger) {
        this.ledger = ledger;
    }

    @Override
    public String version() {
        return "V002";
    }

    @Override
    public String description() {
        return "audit ledger genesis event";
    }

    @Override
    public void apply() {
        ledger.ensureGenesis();
    }
}
