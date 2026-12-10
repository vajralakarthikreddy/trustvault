---
trigger: always_on
---

# TrustVault: project rules (always on)

These rules describe the code AS IT IS. Keep them true: if a change needs a rule to change, stop and ask me first.

## 0. Hard gates (failing one fails the project)
- G1: no access to an unshared document by any id, URL, API call or client trick.
- G2: revoke works on the very next request, on every path.
- G3: VIEW cannot download. Only the owner changes sharing.
- G4: only the owner or an admin can share, revoke or delete.
- G5: exactly one ledger event per action, and no event can be edited or removed through the app.

Priority order: gates > working flows > tests > looks.

## 1. Stack (pinned)
- Java 21, Spring Boot 4.1.x, Maven wrapper. Boot 4 starter names: `spring-boot-starter-webmvc`, `-webmvc-test`, `-security-test`.
- Spring MVC + Thymeleaf UI, plus a JSON API under `/api`, sharing the same services.
- Spring Security 7: form login, servlet (server-side) sessions, CSRF on.
- MongoDB via MongoTemplate. Property prefix in Boot 4 is `spring.mongodb.*`. File bytes in GridFS bucket `vault`.
- Apache Tika (type detection), PDFBox 3 (previews).
- Tests: JUnit, MockMvc, Flapdoodle embedded Mongo (no Docker), ArchUnit.
- No Lombok, no JS framework, no CDN assets, no inline CSS/JS (the CSP forbids them).

## 2. Package map: `com.trustvault`
- `access/`: Gatekeeper, SharingService, TrailService, GrantRepository.
- `ledger/`: AuditLedger, LedgerMac, LedgerTransactions, LedgerLock.
- `vault/`: DocumentService, DocumentRepository, FileStore, UploadInspector, PreviewRenderer.
- `identity/`: SignupService, VaultUserDetailsService, LoginThrottle(+Filter), Auditing*Handler, AdminBootstrap.
- `web/ui`, `web/api`: thin controllers only.
- `migration/`: MigrationRunner, V001Indexes, V002LedgerGenesis.
- `config/`, `common/`.

## 3. Authorization (never weaken)
- Every single-document operation starts with `Gatekeeper.require(actor, docId, Capability)` and uses only the document it returns. Only the Gatekeeper may call `DocumentRepository.findActive` (ArchUnit-enforced).
- Truth table:
  - Owner: all.
  - DOWNLOAD grant: VIEW + DOWNLOAD.
  - VIEW grant: VIEW.
  - Admin without grant: MANAGE only.
  - Others, revoked grants or deleted documents: 404.
- 404 when there is no relationship, identical to a missing document. 403 when related but insufficient. One ACCESS_DENIED event per refusal.
- Read permissions from MongoDB on every request. Never cache them (session, cookie, token, memory).
- Grants are addressed only as `/…/{docId}/grants/{userId}`. Never add a bare grant-id route.
- No bearer links, share tokens or presigned URLs.
- `Actor` comes only from the session (ActorArgumentResolver), never from request input.
- Comment each decision with `// AUTHZ:`.

## 4. View vs download
- VIEW returns `PreviewRenderer` output only: watermarked PNG pages or image, or escaped text.
- DOWNLOAD goes through `DownloadWriter`: octet-stream, attachment, nosniff, no-store, no Range support.

## 5. Ledger
- `AuditLedger` is the only class that touches `ledger_events`. Insert only, `_id = seq`, HMAC chain (`LedgerMac`, key from TV_LEDGER_KEY).
- Never add update or delete methods or routes. ArchUnit and reflection tests guard this.
- Write exactly one event at the decision point:
  - Login events in the form-login handlers, never in event listeners.
  - A state change and its event inside `LedgerTransactions.run(...)`.
  - VIEW and DOWNLOAD logged before bytes are sent; if logging fails, the request fails.

## 6. Accounts and sessions
- BCrypt 12. SignupForm has no role. Admin only from env (AdminBootstrap).
- LoginThrottle: 5 failures per 15 min per email+IP, 20 per email. Generic error messages.
- Session id changes at login, invalidated at logout. Cookie is HttpOnly and SameSite=Lax; prod also Secure with `__Host-tv_session`.

## 7. Input and output
- DTOs are records (API) or JavaBeans (forms). Never bind entities.
- Typed Criteria only. Validate ids with regex before querying.
- Upload: max 10 MB, Tika magic bytes, allowlist PDF/PNG/JPEG/TXT/MD/CSV, and the extension must match. File names are sanitised.
- Templates use `th:text` only. Security headers live in SecurityConfig. Error responses never include stack traces.

## 8. Config
- Secrets only in env vars: MONGODB_URI, TV_LEDGER_KEY, TV_ADMIN_EMAIL, TV_ADMIN_PASSWORD. Also TV_TRANSACTIONS and TV_DISPLAY_ZONE.
- `.env` is gitignored. Prod fails fast (ProdSecretsGuard).
- New database changes become a new `V00N…` Migration. Never edit an applied one.

## 9. UI tokens (static/css/vault.css)
- Colours: white canvas, ink #0B2A55, blue #1F57D6, blue-strong #143F9E, wash #EDF2FD, line #D8E1F0.
- Badges always carry text, never colour alone.
- Hiding a button is never access control.

## 10. Tests
- Real stack, real Mongo. Never mock Gatekeeper or AuditLedger in security tests.
- New `{docId}` routes MUST be added to `StrangerSweepTest.ROUTES` (the build fails otherwise).
- Name tests with threat ids from THREATS.md and keep THREATS.md in sync.

## 11. How you (the agent) work
- Plan first, and wait for my approval on security changes.
- Run `./mvnw test` after each step and paste the summary. Never claim passing tests you did not run.
- Never fix a failing test by weakening a rule (no permitAll, no disabling CSRF, no skipping tests).
- Verify dependency coordinates before adding them.
- End with "Deviations & mistakes". I write PROMPTS.md and make the commits myself.
