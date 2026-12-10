package com.trustvault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Pattern;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import com.trustvault.ledger.AuditLedger;
import com.trustvault.ledger.ChainReport;
import com.trustvault.ledger.LedgerAction;
import com.trustvault.ledger.LedgerEntry;
import com.trustvault.support.Persona;
import com.trustvault.support.VaultTestBase;

/** G5: every action writes exactly one entry (actor, action, document, time); entries cannot be changed. */
class G5LedgerTest extends VaultTestBase {

    // ---------------------------------------------------------------- exactly one entry per action

    @Test
    void signupWritesExactlyOneEvent() throws Exception {
        long before = events("USER_REGISTERED");
        String email = uniqueEmail("dana");
        signup("Dana", email, PASSWORD);
        assertThat(events("USER_REGISTERED")).isEqualTo(before + 1);
        assertThat(lastEvent("USER_REGISTERED").getString("actorEmail")).isEqualTo(email);
    }

    @Test
    void loginWritesExactlyOneSuccessEvent() throws Exception {
        String email = uniqueEmail("erin");
        signup("Erin", email, PASSWORD);
        long before = events("LOGIN_SUCCESS");
        login(email, PASSWORD);
        assertThat(events("LOGIN_SUCCESS")).isEqualTo(before + 1);
    }

    @Test
    void failedLoginWritesExactlyOneFailureEventAndNoSuccess() throws Exception {
        String email = uniqueEmail("finn");
        signup("Finn", email, PASSWORD);
        long failures = events("LOGIN_FAILURE");
        long successes = events("LOGIN_SUCCESS");
        mvc.perform(post("/login").with(csrf()).param("email", email).param("password", "wrong-password-123"))
                .andExpect(status().is3xxRedirection());
        assertThat(events("LOGIN_FAILURE")).isEqualTo(failures + 1);
        assertThat(events("LOGIN_SUCCESS")).isEqualTo(successes);
        assertThat(lastEvent("LOGIN_FAILURE").getString("outcome")).isEqualTo("DENIED");
    }

    @Test
    void logoutWritesExactlyOneEvent() throws Exception {
        Persona alice = persona("Alice");
        long before = events("LOGOUT");
        mvc.perform(post("/logout").session(alice.session()).with(csrf())).andExpect(status().is3xxRedirection());
        assertThat(events("LOGOUT")).isEqualTo(before + 1);
    }

    @Test
    void everyDocumentActionWritesExactlyOneEventWithWhoWhatWhichAndWhen() throws Exception {
        Persona alice = persona("Alice");
        Persona bob = persona("Bob");

        String doc = uploadText(alice, "audit.txt", "audit me");
        assertOne("UPLOAD", doc, alice);

        share(alice, doc, bob, "VIEW");
        assertOne("SHARE", doc, alice);
        assertThat(lastEvent("SHARE").getString("subjectEmail")).isEqualTo(bob.email());

        share(alice, doc, bob, "DOWNLOAD");
        assertOne("SHARE_UPDATED", doc, alice);

        mvc.perform(as(bob, get("/d/" + doc))).andExpect(status().isOk());
        assertOne("VIEW", doc, bob);
        mvc.perform(as(bob, get("/api/documents/" + doc))).andExpect(status().isOk());
        assertThat(events("VIEW", doc)).isEqualTo(2);

        mvc.perform(as(bob, get("/api/documents/" + doc + "/download"))).andExpect(status().isOk());
        assertOne("DOWNLOAD", doc, bob);

        revoke(alice, doc, bob);
        assertOne("REVOKE", doc, alice);

        mvc.perform(as(alice, delete("/api/documents/" + doc)).with(csrf())).andExpect(status().isNoContent());
        assertOne("DELETE", doc, alice);
    }

    @Test
    void aRefusedAttemptWritesOneDeniedEventAndNoAccessEvent() throws Exception {
        Persona alice = persona("Alice");
        Persona mallory = persona("Mallory");
        String doc = uploadText(alice, "x.txt", "x");

        mvc.perform(as(mallory, get("/api/documents/" + doc + "/download"))).andExpect(status().isNotFound());

        assertThat(events("ACCESS_DENIED", doc)).isEqualTo(1);
        assertThat(events("DOWNLOAD", doc)).isZero();
        Document denied = lastEvent("ACCESS_DENIED");
        assertThat(denied.getString("actorId")).isEqualTo(mallory.id());
        assertThat(denied.getString("outcome")).isEqualTo("DENIED");
        assertThat(denied.getDate("at")).isNotNull();
    }

    private void assertOne(String action, String doc, Persona actor) {
        assertThat(events(action, doc)).as(action).isEqualTo(1);
        Document event = lastEvent(action);
        assertThat(event.getString("actorId")).as(action + " actor").isEqualTo(actor.id());
        assertThat(event.getString("actorEmail")).as(action + " actor email").isEqualTo(actor.email());
        assertThat(event.getString("documentId")).as(action + " document").isEqualTo(doc);
        assertThat(event.getDate("at")).as(action + " time").isNotNull();
        assertThat(event.getString("mac")).as(action + " mac").hasSize(64);
    }

    // ---------------------------------------------------------------- append-only

    @Test
    void T15_noRouteCanChangeOrDeleteAnEvent() throws Exception {
        Persona alice = persona("Alice");
        Persona root = admin();
        String doc = uploadText(alice, "x.txt", "x");
        long total = mongo.getCollection("ledger_events").countDocuments();

        String trail = "/api/documents/" + doc + "/events";
        mvc.perform(as(alice, put(trail)).with(csrf())).andExpect(status().isMethodNotAllowed());
        mvc.perform(as(alice, patch(trail)).with(csrf())).andExpect(status().isMethodNotAllowed());
        mvc.perform(as(alice, delete(trail)).with(csrf())).andExpect(status().isMethodNotAllowed());
        mvc.perform(as(alice, post(trail)).with(csrf())).andExpect(status().isMethodNotAllowed());
        mvc.perform(as(root, delete("/api/admin/ledger")).with(csrf())).andExpect(status().isMethodNotAllowed());
        mvc.perform(as(root, put("/api/admin/ledger")).with(csrf())).andExpect(status().isMethodNotAllowed());

        assertThat(mongo.getCollection("ledger_events").countDocuments()).isEqualTo(total);
    }

    @Test
    void T15_theLedgerClassOffersNoWayToChangeHistory() {
        Pattern mutators = Pattern.compile("(?i).*(update|delete|remove|save|edit|replace|modify|drop|clear|truncate).*");
        List<String> offenders = new ArrayList<>();
        for (Method method : AuditLedger.class.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && mutators.matcher(method.getName()).matches()) {
                offenders.add(method.getName());
            }
        }
        assertThat(offenders).isEmpty();
    }

    // ---------------------------------------------------------------- tamper evidence

    @Test
    void T16_editingAStoredEventIsDetected() throws Exception {
        Persona alice = persona("Alice");
        uploadText(alice, "x.txt", "x");
        assertThat(ledger.verify().intact()).isTrue();

        mongo.getCollection("ledger_events")
                .updateOne(Filters.eq("_id", 2L), Updates.set("actorEmail", "someone-else@example.test"));

        ChainReport report = ledger.verify();
        assertThat(report.intact()).isFalse();
        assertThat(report.brokenAtSeq()).isEqualTo(2L);

        Persona root = admin();
        mvc.perform(as(root, get("/api/admin/ledger/verify")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intact").value(false))
                .andExpect(jsonPath("$.brokenAtSeq").value(2));
    }

    @Test
    void T16_deletingAStoredEventIsDetected() throws Exception {
        Persona alice = persona("Alice");
        uploadText(alice, "x.txt", "x");
        mongo.getCollection("ledger_events").deleteOne(Filters.eq("_id", 2L));

        ChainReport report = ledger.verify();
        assertThat(report.intact()).isFalse();
        assertThat(report.brokenAtSeq()).isEqualTo(2L);
    }

    @Test
    void T16_aForgedEventWithoutTheKeyIsDetected() throws Exception {
        Persona alice = persona("Alice");
        uploadText(alice, "x.txt", "x");
        Document head = mongo.getCollection("ledger_events").find().sort(new Document("_id", -1)).first();
        long next = ((Number) head.get("_id")).longValue() + 1;
        mongo.getCollection("ledger_events").insertOne(new Document("_id", next)
                .append("at", new Date())
                .append("actorEmail", "attacker@example.test")
                .append("action", "DOWNLOAD")
                .append("outcome", "ALLOWED")
                .append("prevMac", head.getString("mac"))
                .append("mac", "0".repeat(64)));

        ChainReport report = ledger.verify();
        assertThat(report.intact()).isFalse();
        assertThat(report.brokenAtSeq()).isEqualTo(next);
    }

    @Test
    void T17_concurrentAppendsStayGapFreeAndVerifiable() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Object>> jobs = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                int n = i;
                jobs.add(() -> ledger.append(LedgerEntry.system(LedgerAction.LOGIN_FAILURE, "load " + n)));
            }
            for (Future<Object> f : pool.invokeAll(jobs)) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }
        ChainReport report = ledger.verify();
        assertThat(report.intact()).isTrue();
        assertThat(report.eventsChecked()).isEqualTo(51); // genesis + 50
        assertThat(report.headSeq()).isEqualTo(50);
    }

    // ---------------------------------------------------------------- who may read the trail

    @Test
    void T18_onlyTheOwnerOrAnAdminCanReadADocumentsTrail() throws Exception {
        Persona alice = persona("Alice");
        Persona bob = persona("Bob");
        Persona mallory = persona("Mallory");
        Persona root = admin();
        String doc = uploadText(alice, "x.txt", "x");
        share(alice, doc, bob, "DOWNLOAD");

        mvc.perform(as(alice, get("/api/documents/" + doc + "/events")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.action == 'UPLOAD')]").isNotEmpty());
        mvc.perform(as(root, get("/api/documents/" + doc + "/events"))).andExpect(status().isOk());
        mvc.perform(as(bob, get("/api/documents/" + doc + "/events"))).andExpect(status().isForbidden());
        mvc.perform(as(mallory, get("/api/documents/" + doc + "/events"))).andExpect(status().isNotFound());
        mvc.perform(as(mallory, get("/d/" + doc + "/manage"))).andExpect(status().isNotFound());
    }

    @Test
    void T18_onlyAdminsCanReadTheWholeLedger() throws Exception {
        Persona alice = persona("Alice");
        Persona root = admin();
        mvc.perform(as(alice, get("/api/admin/ledger"))).andExpect(status().isForbidden());
        mvc.perform(as(alice, get("/admin/ledger"))).andExpect(status().isForbidden());
        mvc.perform(as(root, get("/api/admin/ledger"))).andExpect(status().isOk());
        mvc.perform(as(root, get("/admin/ledger"))).andExpect(status().isOk());
    }

    @Test
    void activityPageShowsMyEventsButNotOtherPeoplesDocuments() throws Exception {
        Persona alice = persona("Alice");
        Persona mallory = persona("Mallory");
        uploadText(alice, "alice-only.txt", "x");
        MockHttpSession session = mallory.session();
        String page = body(mvc.perform(get("/activity").session(session)).andExpect(status().isOk()).andReturn());
        assertThat(page).doesNotContain("alice-only.txt");
    }
}
