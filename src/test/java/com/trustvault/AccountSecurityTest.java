package com.trustvault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import com.trustvault.access.AccessGrant;
import com.trustvault.common.Role;
import com.trustvault.identity.User;
import com.trustvault.support.Persona;
import com.trustvault.support.VaultTestBase;
import com.trustvault.vault.DocumentStatus;
import com.trustvault.vault.VaultDocument;

/** Accounts, passwords, sessions and CSRF (threats T08 to T11). */
class AccountSecurityTest extends VaultTestBase {

    @Test
    void T08_signupCannotChooseItsOwnRole() throws Exception {
        String email = uniqueEmail("eve");
        mvc.perform(post("/signup").with(csrf())
                        .param("displayName", "Eve")
                        .param("email", email)
                        .param("password", PASSWORD)
                        .param("confirmPassword", PASSWORD)
                        .param("role", "ADMIN"))
                .andExpect(status().is3xxRedirection());
        assertThat(userByEmail(email).role()).isEqualTo(Role.USER);
    }

    @Test
    void passwordsAreStoredOnlyAsBcryptHashes() throws Exception {
        Persona alice = persona("Alice");
        User stored = userByEmail(alice.email());
        assertThat(stored.passwordHash()).startsWith("{bcrypt}$2").doesNotContain(PASSWORD);
    }

    @Test
    void theSameGenericErrorForUnknownEmailAndWrongPassword() throws Exception {
        Persona alice = persona("Alice");
        mvc.perform(post("/login").with(csrf()).param("email", "nobody@example.test").param("password", PASSWORD))
                .andExpect(redirectedUrl("/login?error"));
        mvc.perform(post("/login").with(csrf()).param("email", alice.email()).param("password", "not-the-password"))
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    void T09_repeatedFailuresLockTheAccountForThisAddress() throws Exception {
        Persona alice = persona("Alice");
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/login").with(csrf()).param("email", alice.email()).param("password", "guess-" + i))
                    .andExpect(redirectedUrl("/login?error"));
        }
        long successes = events("LOGIN_SUCCESS");
        // even the correct password is refused while locked
        mvc.perform(post("/login").with(csrf()).param("email", alice.email()).param("password", PASSWORD))
                .andExpect(redirectedUrl("/login?locked"));
        assertThat(events("LOGIN_SUCCESS")).isEqualTo(successes);
        assertThat(lastEvent("LOGIN_FAILURE").getString("detail")).contains("too many");
    }

    @Test
    void T10_theSessionIdChangesAtLogin() throws Exception {
        String email = uniqueEmail("gus");
        signup("Gus", email, PASSWORD);
        MockHttpSession before = new MockHttpSession();
        String idBefore = before.getId();
        MvcResult result = mvc.perform(post("/login").session(before).with(csrf()).with(r -> { r.setRequestedSessionId(idBefore); r.setRequestedSessionIdValid(true); return r; })
                        .param("email", email).param("password", PASSWORD))
                .andExpect(redirectedUrl("/dashboard"))
                .andReturn();
        assertThat(result.getRequest().getSession(false).getId()).isNotEqualTo(idBefore);
    }

    @Test
    void T10_logoutDestroysTheServerSideSession() throws Exception {
        Persona alice = persona("Alice");
        mvc.perform(post("/logout").session(alice.session()).with(csrf()))
                .andExpect(redirectedUrl("/login?logout"));
        assertThat(alice.session().isInvalid()).isTrue();
    }

    @Test
    void T11_stateChangingRequestsWithoutACsrfTokenAreRejected() throws Exception {
        Persona alice = persona("Alice");
        Persona bob = persona("Bob");
        String doc = uploadText(alice, "x.txt", "x");

        mvc.perform(as(alice, post("/api/documents/" + doc + "/grants"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shareJson(bob.email(), "DOWNLOAD")))
                .andExpect(status().isForbidden());
        mvc.perform(as(alice, post("/d/" + doc + "/delete"))).andExpect(status().isForbidden());

        assertThat(mongo.count(new Query(), AccessGrant.class)).isZero();
        assertThat(mongo.findById(doc, VaultDocument.class).status()).isEqualTo(DocumentStatus.ACTIVE);
    }

    @Test
    void weakOrMismatchedPasswordsAndDuplicateEmailsAreRejected() throws Exception {
        String email = uniqueEmail("hal");
        mvc.perform(post("/signup").with(csrf()).param("displayName", "Hal").param("email", email)
                        .param("password", "short").param("confirmPassword", "short"))
                .andExpect(status().isOk());
        mvc.perform(post("/signup").with(csrf()).param("displayName", "Hal").param("email", email)
                        .param("password", PASSWORD).param("confirmPassword", PASSWORD + "x"))
                .andExpect(status().isOk());
        assertThat(userByEmail(email)).isNull();

        signup("Hal", email, PASSWORD);
        mvc.perform(post("/signup").with(csrf()).param("displayName", "Hal 2").param("email", email.toUpperCase())
                        .param("password", PASSWORD).param("confirmPassword", PASSWORD))
                .andExpect(status().isOk());
    }

    @Test
    void publicPagesArePublicAndEverythingElseNeedsASession() throws Exception {
        mvc.perform(get("/login")).andExpect(status().isOk());
        mvc.perform(get("/signup")).andExpect(status().isOk());
        mvc.perform(get("/healthz")).andExpect(status().isOk());
        mvc.perform(get("/dashboard")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }
}
