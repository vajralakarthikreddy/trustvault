package com.trustvault.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.jayway.jsonpath.JsonPath;
import com.trustvault.common.Ids;
import com.trustvault.common.Role;
import com.trustvault.identity.LoginThrottle;
import com.trustvault.identity.User;
import com.trustvault.ledger.AuditLedger;

/**
 * Base for security tests: the REAL application (security filters, Gatekeeper, ledger)
 * against a REAL MongoDB (Flapdoodle). Nothing security-relevant is mocked. Users sign
 * in through the real POST /login, so sessions, CSRF and login auditing are exercised too.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class VaultTestBase {

    protected static final String PASSWORD = "Correct-Horse-Battery-42";

    @Autowired
    protected WebApplicationContext context;
    @Autowired
    protected MongoTemplate mongo;
    @Autowired
    protected PasswordEncoder passwordEncoder;
    @Autowired
    protected LoginThrottle throttle;
    @Autowired
    protected AuditLedger ledger;

    protected MockMvc mvc;

    @BeforeEach
    void resetWorld() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        for (String collection : List.of("users", "documents", "grants", "ledger_events", "vault.files",
                "vault.chunks")) {
            mongo.getCollection(collection).deleteMany(new Document());
        }
        throttle.clear();
        ledger.ensureGenesis();
    }

    // ------------------------------------------------------------ people

    protected Persona persona(String name) throws Exception {
        String email = uniqueEmail(name);
        signup(name, email, PASSWORD);
        User user = userByEmail(email);
        return new Persona(user.id(), email, login(email, PASSWORD));
    }

    protected Persona admin() throws Exception {
        String email = uniqueEmail("root");
        mongo.insert(new User(Ids.newUserId(), email, "Root Admin", passwordEncoder.encode(PASSWORD), Role.ADMIN,
                Instant.now()));
        User user = userByEmail(email);
        return new Persona(user.id(), email, login(email, PASSWORD));
    }

    protected String uniqueEmail(String name) {
        return name.toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
    }

    protected void signup(String name, String email, String password) throws Exception {
        mvc.perform(post("/signup").with(csrf())
                        .param("displayName", name)
                        .param("email", email)
                        .param("password", password)
                        .param("confirmPassword", password))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?registered"));
    }

    protected MockHttpSession login(String email, String password) throws Exception {
        MvcResult result = mvc.perform(post("/login").with(csrf())
                        .param("email", email)
                        .param("password", password))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"))
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return session;
    }

    protected User userByEmail(String email) {
        return mongo.findOne(query(where("email").is(email)), User.class);
    }

    // ------------------------------------------------------------ documents & sharing

    protected String uploadText(Persona owner, String fileName, String content) throws Exception {
        return upload(owner, fileName, "text/plain", content.getBytes(StandardCharsets.UTF_8));
    }

    protected String upload(Persona owner, String fileName, String contentType, byte[] bytes) throws Exception {
        MvcResult result = mvc.perform(multipart("/api/documents")
                        .file(new MockMultipartFile("file", fileName, contentType, bytes))
                        .session(owner.session())
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();
        String id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id;
    }

    protected void share(Persona owner, String documentId, Persona grantee, String level) throws Exception {
        mvc.perform(post("/api/documents/" + documentId + "/grants")
                        .session(owner.session())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shareJson(grantee.email(), level)))
                .andExpect(status().is2xxSuccessful());
    }

    protected void revoke(Persona owner, String documentId, Persona grantee) throws Exception {
        mvc.perform(delete("/api/documents/" + documentId + "/grants/" + grantee.id())
                        .session(owner.session())
                        .with(csrf()))
                .andExpect(status().isNoContent());
    }

    protected static String shareJson(String email, String level) {
        return "{\"email\":\"" + email + "\",\"level\":\"" + level + "\"}";
    }

    /** Attaches the persona's session to a request. */
    protected static MockHttpServletRequestBuilder as(Persona persona, MockHttpServletRequestBuilder request) {
        return request.session(persona.session());
    }

    protected String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------ ledger

    protected long events(String action) {
        return mongo.count(query(where("action").is(action)), "ledger_events");
    }

    protected long events(String action, String documentId) {
        return mongo.count(query(where("action").is(action).and("documentId").is(documentId)), "ledger_events");
    }

    protected Document lastEvent(String action) {
        Query q = query(where("action").is(action)).with(Sort.by(Sort.Direction.DESC, "_id")).limit(1);
        return mongo.findOne(q, Document.class, "ledger_events");
    }
}
