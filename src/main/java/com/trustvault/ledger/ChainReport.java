package com.trustvault.ledger;

import java.time.Instant;

/** Result of walking the whole ledger and recomputing every MAC. */
public record ChainReport(
        boolean intact,
        long eventsChecked,
        Long brokenAtSeq,
        String problem,
        long headSeq,
        String headMac,
        Instant checkedAt) {
}
