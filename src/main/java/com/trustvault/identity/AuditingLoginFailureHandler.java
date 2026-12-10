package com.trustvault.identity;

import java.io.IOException;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import com.trustvault.common.Text;
import com.trustvault.ledger.AuditLedger;
import com.trustvault.ledger.LedgerAction;
import com.trustvault.ledger.LedgerEntry;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Writes exactly one LOGIN_FAILURE per failed attempt and counts it towards the throttle.
 * The user always sees the same generic message, whether the email exists or not.
 */
@Component
public class AuditingLoginFailureHandler extends SimpleUrlAuthenticationFailureHandler {

    private final AuditLedger ledger;
    private final LoginThrottle throttle;

    public AuditingLoginFailureHandler(AuditLedger ledger, LoginThrottle throttle) {
        super("/login?error");
        this.ledger = ledger;
        this.throttle = throttle;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException, ServletException {
        String email = Text.email(request.getParameter("email"));
        String ip = request.getRemoteAddr();
        throttle.recordFailure(email, ip);
        ledger.append(LedgerEntry.anonymous(email, ip, LedgerAction.LOGIN_FAILURE)
                .detail("invalid email or password")
                .denied());
        super.onAuthenticationFailure(request, response, exception);
    }
}
