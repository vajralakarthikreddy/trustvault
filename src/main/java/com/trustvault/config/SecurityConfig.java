package com.trustvault.config;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.util.matcher.RequestMatcher;

import com.trustvault.identity.AuditingLoginFailureHandler;
import com.trustvault.identity.AuditingLoginSuccessHandler;
import com.trustvault.identity.AuditingLogoutHandler;
import com.trustvault.identity.LoginThrottle;
import com.trustvault.identity.LoginThrottleFilter;
import com.trustvault.ledger.AuditLedger;

/**
 * Authentication and request-level security.
 *
 * This layer only answers "is someone signed in?" and "is this an admin URL?". The real
 * per-document decision ("may THIS user do THIS to THIS document?") is made for every
 * request by {@link com.trustvault.access.Gatekeeper}. Hiding a button is never access control.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "img-src 'self' data:",
            "script-src 'self'",
            "style-src 'self'",
            "font-src 'self'",
            "object-src 'none'",
            "base-uri 'none'",
            "frame-ancestors 'none'",
            "form-action 'self'");

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
            AuditingLoginSuccessHandler loginSuccess,
            AuditingLoginFailureHandler loginFailure,
            AuditingLogoutHandler logoutAudit,
            LoginThrottle throttle,
            AuditLedger ledger,
            @Value("${server.servlet.session.cookie.name:tv_session}") String sessionCookie) throws Exception {

        // JSON API callers get a plain 401 instead of a redirect to the login page.
        RequestMatcher api = request -> request.getRequestURI().startsWith(request.getContextPath() + "/api/");

        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login", "/signup", "/healthz", "/api/csrf", "/error", "/error/**",
                                "/css/**", "/js/**", "/img/**", "/favicon.svg")
                        .permitAll()
                        .requestMatchers("/admin/**", "/api/admin/**").hasRole("ADMIN")
                        // Deny by default: everything else needs a signed-in user, and then the
                        // Gatekeeper decides per document.
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .successHandler(loginSuccess)
                        .failureHandler(loginFailure)
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .addLogoutHandler(logoutAudit)
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies(sessionCookie)
                        .logoutSuccessUrl("/login?logout"))
                .sessionManagement(session -> session
                        // new session id at login: defeats session fixation (T10)
                        .sessionFixation(fixation -> fixation.changeSessionId()))
                .exceptionHandling(errors -> errors
                        .defaultAuthenticationEntryPointFor(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED), api).defaultAuthenticationEntryPointFor(new LoginUrlAuthenticationEntryPoint("/login"), request -> true))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31_536_000))
                        .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy",
                                "camera=(), microphone=(), geolocation=(), payment=()")))
                // CSRF protection stays ON for every state-changing request (forms and API).
                .addFilterBefore(new LoginThrottleFilter(throttle, ledger), UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /** BCrypt with cost 12, wrapped so stored hashes are prefixed "{bcrypt}" and can be upgraded later. */
    @Bean
    PasswordEncoder passwordEncoder() {
        Map<String, PasswordEncoder> encoders = Map.of("bcrypt", new BCryptPasswordEncoder(12));
        return new DelegatingPasswordEncoder("bcrypt", encoders);
    }
}
