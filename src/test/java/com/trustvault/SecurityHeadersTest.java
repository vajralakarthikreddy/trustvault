package com.trustvault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import com.trustvault.support.Persona;
import com.trustvault.support.VaultTestBase;

/** Browser-side defences: CSP, clickjacking, sniffing, referrer leaks, caching, HSTS (T12, T20, T25). */
class SecurityHeadersTest extends VaultTestBase {

    @Test
    void pagesAndApiResponsesCarryTheSecurityHeaders() throws Exception {
        Persona alice = persona("Alice");
        for (String path : new String[] {"/dashboard", "/api/documents"}) {
            MockHttpServletResponse response = mvc.perform(as(alice, get(path)))
                    .andExpect(status().isOk()).andReturn().getResponse();
            assertThat(response.getHeader("Content-Security-Policy")).as(path)
                    .contains("default-src 'self'")
                    .contains("script-src 'self'")
                    .contains("frame-ancestors 'none'")
                    .contains("object-src 'none'");
            assertThat(response.getHeader("X-Frame-Options")).as(path).isEqualTo("DENY");
            assertThat(response.getHeader("X-Content-Type-Options")).as(path).isEqualTo("nosniff");
            assertThat(response.getHeader("Referrer-Policy")).as(path).isEqualTo("no-referrer");
            assertThat(response.getHeader("Cache-Control")).as(path).contains("no-store");
        }
    }

    @Test
    void httpsResponsesCarryStrictTransportSecurity() throws Exception {
        Persona alice = persona("Alice");
        MockHttpServletResponse response = mvc.perform(as(alice, get("/dashboard")).secure(true))
                .andReturn().getResponse();
        assertThat(response.getHeader("Strict-Transport-Security")).contains("max-age=31536000");
    }
}
