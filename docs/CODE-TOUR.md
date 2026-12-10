# Code tour: read this before the walkthrough

You will be asked to explain and change this code live. Read the files in this order, about 45 minutes in total.

## 1. One request, end to end: "Bob downloads Alice's report"

`GET /api/documents/doc_X/download` with Bob's session cookie travels like this:

1. **`config/SecurityConfig`**: Is anyone signed in? Bob's session holds only his identity (`VaultPrincipal`). If nobody is signed in, the response is 401.
2. **`web/ActorArgumentResolver`**: Builds an `Actor` (id, email, role, IP) from the **session**. Nothing comes from the request body or URL.
3. **`web/api/ApiDocumentController.download`**: One line. It calls the service and hands the result to `DownloadWriter`. No checks happen here on purpose.
4. **`vault/DocumentService.download`**: The first line is `gatekeeper.require(actor, docId, Capability.DOWNLOAD)`.
5. **`access/Gatekeeper.require`**, the heart of the system. Read it top to bottom:
   - Is the id well-formed? If not, 404.
   - Load the document fresh from MongoDB, ACTIVE only. Missing means 404.
   - Is Bob the owner? Then allow.
   - Admin and MANAGE? Then allow (no content).
   - Is there an ACTIVE grant for (this document, Bob)? If not, 404.
   - DOWNLOAD wanted but the grant is VIEW? Then 403.
   - Every "no" writes one `ACCESS_DENIED` ledger event.
6. Back in **`DocumentService.download`**: It opens the GridFS stream, then writes **one DOWNLOAD ledger event before any byte is sent**. If that write fails, the request fails.
7. **`web/DownloadWriter`**: Sends the bytes as an attachment with `nosniff` and `no-store`.

**Why revoke is immediate:** step 5 reads the grant from the database on every request. Revoking (`SharingService.revoke`) just sets that grant's `status` to `REVOKED`, so the very next request sees no ACTIVE grant and gets a 404.

## 2. The ledger in 5 sentences (`ledger/AuditLedger`)

- Events are only ever **inserted**, with `_id = seq` (0, 1, 2…), so each number exists at most once.
- Each event stores the previous event's MAC (`prevMac`) and its own `mac = HMAC(key, its fields + prevMac)`. The key lives in an environment variable, never in the database.
- `verify()` recomputes every MAC from #0. If someone edits, deletes, reorders or forges an event in the database, the chain breaks at exactly that event.
- `LedgerTransactions.run` puts "change + its event" in one MongoDB transaction, so you never get one without the other.
- Login events are written by the form-login success and failure handlers, which run exactly once per login.

## 3. Questions you should be able to answer

1. Why is a stranger told 404 rather than 403? (So they cannot learn which ids exist.)
2. Why is the revoke route `/documents/{docId}/grants/{userId}` and not `/grants/{grantId}`? (Grant IDOR, T06.)
3. Why can a VIEW user not get the PDF? (VIEW only returns PNG renders from `PreviewRenderer`.)
4. What stops a new route from skipping the Gatekeeper? (`StrangerSweepTest` and `ArchitectureTest`.)
5. Why are MongoDB ObjectIds never exposed? (They contain a timestamp and a counter, so they are guessable.)
6. What can the ledger NOT detect? (Deleting the newest events, or an attacker holding both the database and the key. See THREATS.md T16.)

## 4. Likely live-change requests, and where you'd make them

| Request | Where |
|---|---|
| "Grants expire after N days" | Add `expiresAt` to `AccessGrant`. In `Gatekeeper`, treat an expired grant like none. Add a field to the share form. Add a G2-style test. |
| "Add a COMMENT permission level" | Add it to `AccessLevel`, then decide its place in the `Gatekeeper` switch and add a test row to `StrangerSweepTest`. |
| "Owner can see who viewed in the last hour" | `AuditLedger.page` with `LedgerScope.document(id)` plus an action filter and a `since` criterion. Show it on the manage page. |
| "Lock accounts after 10 failures instead of 5" | `tv.throttle-max-failures` in `application.yml`, then update the `T09` test. |
| "New endpoint X on a document" | Call `gatekeeper.require` first, add it to `StrangerSweepTest.ROUTES`, then add a test. |
