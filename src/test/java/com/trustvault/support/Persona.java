package com.trustvault.support;

import org.springframework.mock.web.MockHttpSession;

/** A signed-in test user: alice (owner), bob (grantee), mallory (stranger), root (admin). */
public record Persona(String id, String email, MockHttpSession session) {
}
