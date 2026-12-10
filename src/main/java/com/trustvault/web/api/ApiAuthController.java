package com.trustvault.web.api;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.trustvault.common.Actor;
import com.trustvault.web.api.ApiDtos.CsrfDto;
import com.trustvault.web.api.ApiDtos.MeDto;

/**
 * API clients (curl, tests) sign in with the same form login as the browser:
 *   1. GET  /api/csrf          gives a token bound to your session cookie
 *   2. POST /login             with email, password, _csrf
 *   3. GET  /api/csrf          again, because the token changes at login
 *   4. send X-CSRF-TOKEN with every POST/DELETE
 */
@RestController
public class ApiAuthController {

    @GetMapping("/api/csrf")
    public CsrfDto csrf(CsrfToken token) {
        return new CsrfDto(token.getHeaderName(), token.getParameterName(), token.getToken());
    }

    @GetMapping("/api/me")
    public MeDto me(Actor actor) {
        return new MeDto(actor.userId(), actor.email(), actor.displayName(), actor.role().name());
    }
}
