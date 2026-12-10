package com.trustvault.identity;

import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;

import com.trustvault.ledger.AuditLedger;
import com.trustvault.ledger.LedgerAction;
import com.trustvault.ledger.LedgerEntry;
import com.trustvault.ledger.Outcome;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Writes one LOGOUT event. The session itself is invalidated by Spring Security. */
@Component
public class AuditingLogoutHandler implements LogoutHandler {

    private final AuditLedger ledger;

    public AuditingLogoutHandler(AuditLedger ledger) {
        this.ledger = ledger;
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof VaultPrincipal principal) {
            ledger.append(new LedgerEntry(principal.userId(), principal.getUsername(), LedgerAction.LOGOUT, null, null,
                    null, null, null, Outcome.ALLOWED, request.getRemoteAddr()));
        }
    }
}
