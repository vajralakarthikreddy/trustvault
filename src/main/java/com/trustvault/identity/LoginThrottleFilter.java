package com.trustvault.identity;

import java.io.IOException;

import org.springframework.web.filter.OncePerRequestFilter;

import com.trustvault.common.Text;
import com.trustvault.ledger.AuditLedger;
import com.trustvault.ledger.LedgerAction;
import com.trustvault.ledger.LedgerEntry;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Runs in the security filter chain just before the login filter. A locked-out email+IP
 * is refused before its password is even checked. Created inside SecurityConfig and
 * deliberately not a Spring bean, so it is not registered twice as a servlet filter.
 */
public class LoginThrottleFilter extends OncePerRequestFilter {

    private final LoginThrottle throttle;
    private final AuditLedger ledger;

    public LoginThrottleFilter(LoginThrottle throttle, AuditLedger ledger) {
        this.throttle = throttle;
        this.ledger = ledger;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean loginAttempt = "POST".equals(request.getMethod())
                && (request.getContextPath() + "/login").equals(request.getRequestURI());
        if (loginAttempt) {
            String email = Text.email(request.getParameter("email"));
            String ip = request.getRemoteAddr();
            if (throttle.isLocked(email, ip)) {
                ledger.append(LedgerEntry.anonymous(email, ip, LedgerAction.LOGIN_FAILURE)
                        .detail("refused: too many failed attempts")
                        .denied());
                response.sendRedirect(request.getContextPath() + "/login?locked");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
