# TrustVault

Secure document sharing:

- The wrong person genuinely cannot reach a file.
- Every access is recorded in an audit trail that cannot be quietly edited.
- Revoking access takes effect on the very next request.

**Live:** `https://YOUR-DEPLOYMENT-URL` · **Stack:** Java 21, Spring Boot 4.1, Spring Security 7, Thymeleaf, MongoDB (Atlas) with GridFS

---

## Features

- **Accounts.** Sign up and sign in. Passwords are hashed with BCrypt. Sessions live on the server.
- **Upload.** Files are private by default. The server checks the real file type from the file's bytes.
- **Share.** Give a colleague **View** access (a watermarked preview) or **Download** access (the original file).
- **Revoke.** Access ends immediately, including for open tabs, old links and ids that worked a minute ago.
- **Audit trail.** Every upload, share, revoke, view, download, sign-in and refused attempt is recorded. The trail is append-only and hash-chained, so tampering is visible.
- **Dashboard.** Pages for my documents, shared with me, activity, and an admin ledger with chain verification.

## The five guarantees and where they live

| Gate | How it is enforced | Code | Proof (tests) |
|---|---|---|---|
| **G1** No unauthorised access | Every document request goes through `Gatekeeper.require(...)` on the server. A stranger gets the same 404 as for a document that does not exist. | `access/Gatekeeper.java` | `G1UnauthorizedAccessTest`, `StrangerSweepTest` |
| **G2** Revoke is immediate | Permissions are read from MongoDB on every request and never cached in the session, cookies or memory. There are no bearer or presigned links. | `Gatekeeper`, `GrantRepository.findActive` | `G2RevocationTest` |
| **G3** Levels enforced | VIEW only ever receives a server-rendered, watermarked preview. DOWNLOAD is checked separately. Only the owner can change sharing. | `Gatekeeper`, `PreviewRenderer`, `SharingService` | `G3PermissionLevelTest` |
| **G4** Owners only | Share, revoke and delete need MANAGE: the owner, or an admin. Grants are addressed as `/documents/{docId}/grants/{userId}`, never by a bare grant id. | `SharingService`, `DocumentService.delete` | `G4OwnerOnlyTest`, `StrangerSweepTest` |
| **G5** Tamper-evident audit | Exactly one event per action, written at the decision point. The ledger is insert-only, and each event is HMAC-chained to the previous one. `verify()` finds any edited, deleted or forged event. | `ledger/AuditLedger.java`, `LedgerMac.java` | `G5LedgerTest`, `ArchitectureTest` |

All threats, controls and tests are listed in **[THREATS.md](THREATS.md)**.

## Architecture

```mermaid
flowchart LR
    B[Browser / API client] -->|HTTPS, session cookie, CSRF| SEC[Spring Security<br/>login, CSRF, headers, throttle]
    SEC --> UI[web/ui controllers<br/>Thymeleaf pages]
    SEC --> API[web/api controllers<br/>JSON]
    UI --> SVC[DocumentService / SharingService / TrailService]
    API --> SVC
    SVC --> GK{Gatekeeper<br/>every document decision}
    GK --> DB[(MongoDB<br/>users, documents, grants)]
    SVC --> FS[(GridFS<br/>file bytes)]
    SVC --> LED[AuditLedger<br/>append-only, HMAC chain]
    GK --> LED
    LED --> LDB[(ledger_events)]
```

```
src/main/java/com/trustvault/
├── access/      Gatekeeper (authorization), SharingService, TrailService, grants
├── ledger/      AuditLedger, LedgerMac (HMAC chain), LedgerTransactions
├── vault/       DocumentService, FileStore (GridFS), UploadInspector, PreviewRenderer
├── identity/    accounts, login/logout auditing, LoginThrottle, AdminBootstrap
├── web/ui/      Thymeleaf page controllers (thin)
├── web/api/     JSON controllers (thin)
├── migration/   V001 indexes, V002 ledger genesis
├── config/      SecurityConfig, VaultProperties, ProdSecretsGuard
└── common/      Actor, Ids, exceptions
```

Controllers never touch the database. `ArchitectureTest` fails the build if one does, if anything other than the Gatekeeper loads a single document, or if the ledger package ever calls an update or delete.

## How authorization works

`Gatekeeper.require(actor, documentId, capability)` is called first by every service method that touches one document.

|  | VIEW | DOWNLOAD | MANAGE (share / revoke / delete / trail) |
|---|---|---|---|
| Owner | ✅ | ✅ | ✅ |
| Active DOWNLOAD grant | ✅ | ✅ | 403 |
| Active VIEW grant | ✅ | 403 | 403 |
| Admin, no grant | 403 | 403 | ✅ (least privilege: no content) |
| Anyone else, revoked grant, deleted document | 404 | 404 | 404 |

A malformed id is rejected before any database query. Every refusal writes one `ACCESS_DENIED` event.

## How the audit ledger works

- Each event is stored with `_id = seq` (0, 1, 2, …). It records a server timestamp, actor, action, document, subject, detail, outcome and IP.
- Each event also stores `prevMac`, the previous event's MAC, and its own `mac = HMAC-SHA256(TV_LEDGER_KEY, canonical(fields) + prevMac)`.
- **Append-only.** `AuditLedger` is the only class that touches `ledger_events`, and it only ever inserts. No route can change an event: PUT, PATCH and DELETE return 405.
- **Tamper-evident.** `verify()` walks the chain from #0. Changing, deleting, reordering or forging any event breaks it at that exact event. The admin dashboard shows the result.
- **Exactly once.** Each event is written once, where the decision is made. Login events come from the form-login handlers, not event listeners, which can fire twice.
- **All or nothing.** A state change and its event run in one MongoDB transaction. Views and downloads are recorded before any byte is sent; if recording fails, the request fails.

## Run it locally (no Docker needed)

**You need:** Java 21, and either a free [MongoDB Atlas](https://www.mongodb.com/atlas) cluster (recommended) or a local MongoDB Community Server.

```bash
cp .env.example .env            # then edit .env: MONGODB_URI, TV_LEDGER_KEY, ...
./mvnw spring-boot:run          # Windows: mvnw.cmd spring-boot:run
```

Open http://localhost:8080. The `dev` profile is the default.

- Without `TV_ADMIN_EMAIL`, the dev profile creates the admin `admin@trustvault.local` with password `ChangeMe-Dev-Only-2026`. Dev only.
- Generate a ledger key with `openssl rand -base64 48`.
- A local standalone `mongod` does not support transactions, so set `TV_TRANSACTIONS=false` for it. Atlas supports them.

## Tests

```bash
./mvnw test
```

- The tests run the real application against a real MongoDB, started automatically by Flapdoodle. The first run downloads MongoDB, about 100 MB.
- Nothing security-related is mocked. Users sign in through the real login form.
- **Live attack suite:** this runs the same attacks over HTTPS against your **own** deployment:
  ```bash
  ./mvnw test -Dtest=LiveAttackSuiteTest -Dtv.target=https://YOUR-DEPLOYMENT-URL
  ```

## Deploy

**Render (simplest).**
1. Push to GitHub.
2. In Render, choose New → Blueprint and select the repo. It reads `render.yaml` and builds the `Dockerfile` in the cloud.
3. Set `MONGODB_URI`, `TV_LEDGER_KEY`, `TV_ADMIN_EMAIL` and `TV_ADMIN_PASSWORD` in the dashboard.
4. In Atlas → Network Access, allow Render's outbound IPs, or `0.0.0.0/0` together with a strong, app-only database user.

The free plan sleeps when idle, so the first request after a while takes about a minute.

**AWS EC2.** See [deploy/ec2/README.md](deploy/ec2/README.md). It covers the jar, systemd, and Caddy for automatic HTTPS.

Production refuses to start without a strong ledger key, an admin and a database URI (`ProdSecretsGuard`).

## Configuration

| Variable | Purpose |
|---|---|
| `MONGODB_URI` | MongoDB connection string, including the database name |
| `TV_LEDGER_KEY` | Base64 HMAC key for the ledger chain, 32+ bytes. **Never change it after go-live**, because old events would stop verifying. |
| `TV_ADMIN_EMAIL` / `TV_ADMIN_PASSWORD` | First admin, created once at startup if no admin exists |
| `TV_TRANSACTIONS` | `true` for Atlas or any replica set, `false` for a standalone mongod |
| `TV_DISPLAY_ZONE` | Time zone for showing timestamps, e.g. `Asia/Kolkata`. Storage is always UTC. |
| `SPRING_PROFILES_ACTIVE` | `prod` in production |

## API (same rules as the UI)

```bash
B=https://YOUR-DEPLOYMENT-URL; J=cookies.txt
csrf() { curl -s -b $J -c $J $B/api/csrf | sed -E 's/.*"token":"([^"]+)".*/\1/'; }

T=$(csrf); curl -s -b $J -c $J -X POST $B/login -d "email=alice@example.com&password=...&_csrf=$T" -o /dev/null
T=$(csrf)   # the token changes at login

curl -b $J -H "X-CSRF-TOKEN: $T" -F file=@report.pdf $B/api/documents                  # upload  -> {"id":"doc_..."}
curl -b $J $B/api/documents                                                             # mine
curl -b $J $B/api/documents/shared                                                      # shared with me
curl -b $J $B/api/documents/doc_ID                                                      # view (watermarked preview)
curl -b $J -OJ $B/api/documents/doc_ID/download                                         # download (needs DOWNLOAD)
curl -b $J -H "X-CSRF-TOKEN: $T" -H 'Content-Type: application/json' \
     -d '{"email":"bob@example.com","level":"VIEW"}' $B/api/documents/doc_ID/grants    # share / change level
curl -b $J -H "X-CSRF-TOKEN: $T" -X DELETE $B/api/documents/doc_ID/grants/usr_ID        # revoke
curl -b $J -H "X-CSRF-TOKEN: $T" -X DELETE $B/api/documents/doc_ID                      # delete
curl -b $J $B/api/documents/doc_ID/events                                               # document trail (owner/admin)
curl -b $J $B/api/activity                                                              # my activity
curl -b $J $B/api/admin/ledger/verify                                                   # chain check (admin)
```

## Known limitations (honest list)

- **Sessions are in server memory**, so a restart signs everyone out. Permissions are unaffected: they are always read from the database.
- **The ledger lock is per JVM.** The app is designed to run as one instance. With several instances, the unique `seq` index and retries still prevent gaps and duplicates, at some cost to throughput.
- **View-only users can still take screenshots.** The watermark (their email and the time) makes any leak traceable, but no web app can stop a screenshot.
- **A chain alone cannot detect deleting the newest events.** Mitigation: give the app's database user only `find` and `insert` on `ledger_events` (an Atlas custom role), and keep the key out of the database. See THREATS.md T16.
- **Signing up and sharing reveal whether an email has an account.** This is accepted for usability. See T22.
- **Preview types:** PDF, PNG, JPEG and text get previews. Other types are refused at upload.
