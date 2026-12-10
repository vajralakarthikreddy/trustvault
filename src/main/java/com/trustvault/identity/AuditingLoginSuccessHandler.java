package com.trustvault.identity;

import java.io.IOException;

import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import com.trustvault.ledger.AuditLedger;
import com.trustvault.ledger.LedgerAction;
import com.trustvault.ledger.LedgerEntry;
import com.trustvault.ledger.Outcome;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Writes exactly one LOGIN_SUCCESS per successful login. This is done here, in the
 * form-login handler, rather than in an ApplicationEvent listener, because Spring
 * Security can publish authentication events more than once per login.
 */
@Component
public class AuditingLoginSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    private final AuditLedger ledger;
    private final LoginThrottle throttle;

    public AuditingLoginSuccessHandler(AuditLedger ledger, LoginThrottle throttle) {
        this.ledger = ledger;
        this.throttle = throttle;
        setDefaultTargetUrl("/dashboard");
        setAlwaysUseDefaultTargetUrl(false);
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws ServletException, IOException {
        if (authentication.getPrincipal() instanceof VaultPrincipal principal) {
            String ip = request.getRemoteAddr();
            throttle.reset(principal.getUsername(), ip);
            ledger.append(new LedgerEntry(principal.userId(), principal.getUsername(), LedgerAction.LOGIN_SUCCESS,
                    null, null, null, null, null, Outcome.ALLOWED, ip));
        }
        super.onAuthenticationSuccess(request, response, authentication);
    }
}
