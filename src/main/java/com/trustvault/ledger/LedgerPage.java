package com.trustvault.ledger;

import java.util.List;

public record LedgerPage(List<LedgerView> items, int page, int size, long total) {

    public int totalPages() {
        return size <= 0 ? 0 : (int) Math.max(1, (total + size - 1) / size);
    }

    public boolean hasPrevious() {
        return page > 0;
    }

    public boolean hasNext() {
        return page + 1 < totalPages();
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }
}
