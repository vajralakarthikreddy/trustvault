# THREATS.md: how someone could get in, and what stops them

**Attacker model.** The attacker has an ordinary account, and possibly a stolen copy of another user's link. They can:
- send any HTTP request directly (curl, Burp, a script);
- change any id or URL;
- replay old requests;
- upload hostile files.

A stronger attacker with direct database access is considered for the audit ledger (T16).

**Principles used everywhere:**
1. **The server decides.** One class, `Gatekeeper`, makes every per-document decision, on every request.
2. **Deny by default.** Unknown is refused, and refused looks like "does not exist".
3. **No cached permissions.** A revoke is just a database update that the next request reads.
4. **Record every decision.** Allowed and refused actions are written to an append-only, HMAC-chained ledger.

Every "Test" cell below names a real test in `src/test/java/com/trustvault/`. Run them all with `./mvnw test`.

---

## Access to documents (G1, G2, G3, G4)

| ID | Threat | Where it could happen | Control | Tests that prove it | Residual risk |
|---|---|---|---|---|---|
| **T01** | Guessing or changing a document id or URL (IDOR) | `/d/{id}`, `/api/documents/{id}` and every sub-route | `Gatekeeper.require` on every route. No relationship gets a 404 identical to a non-existent id. Ids are 128-bit random (`Ids`), but secrecy of ids is **not** relied on. | `G1UnauthorizedAccessTest.T01_*`, `StrangerSweepTest.aStrangerIsRefusedWith404OnEveryDocumentRoute` | None known |
| **T02** | Calling the API directly to bypass the UI | `web/api/*` | UI and API controllers are thin. Both call the same services, which call the Gatekeeper. `ArchitectureTest` forbids controllers from touching repositories. | `G1UnauthorizedAccessTest.T02_strangerCannotUseTheApiDirectly`, `ArchitectureTest.controllersNeverTouchRepositoriesOrTheDatabaseDirectly` | None known |
| **T03** | A VIEW user downloading anyway (forced browsing, API) | `/d/{id}/download`, `/api/documents/{id}/download` | DOWNLOAD needs a DOWNLOAD grant (`Gatekeeper`). VIEW responses are server-rendered PNG pages or escaped text, never the original bytes (`PreviewRenderer`). | `G3PermissionLevelTest.T03_viewGrantCannotDownloadThroughTheUiOrTheApi`, `.viewNeverReturnsTheOriginalPdfBytesOrItsText`, `.downgradingToViewBlocksDownloadAgainImmediately` | Screenshots of the preview. Mitigated by a watermark with the viewer's email and time. |
| **T04** | Re-using a link, id or bookmark after revoke | any content route | No bearer links, share tokens or presigned URLs exist. The grant is read from MongoDB on every request. | `G2RevocationTest.T04_T05_revokeTakesEffectOnTheNextRequestInTheSameOpenSession`, `.revokingThroughTheUiFormIsJustAsImmediate`, `LiveAttackSuiteTest` | None known |
| **T05** | An already-open session keeps access after revoke | session | The session stores identity only (`VaultPrincipal`), never permissions. | same as T04 | None known |
| **T06** | Grant IDOR: revoking or altering a grant on someone else's document | `DELETE …/grants/{userId}` | There is no `/grants/{grantId}` route. MANAGE on **this** document is checked first, then the grant is looked up by (document, user). | `G4OwnerOnlyTest.T06_strangerCannotRevokeSomeoneElsesGrant`, `.T06_aGrantCannotBeReachedThroughADifferentDocument` | None known |
| **T07** | A grantee re-shares, upgrades themselves, or removes others | share and revoke routes | MANAGE is only granted to the owner or an admin. | `G3PermissionLevelTest.T07_*`, `G4OwnerOnlyTest.granteeCannotShareRevokeOrDelete` | None known |
| **T23** | Reaching a deleted document | any route | The Gatekeeper only loads ACTIVE documents. Delete ends every grant in the same transaction, then removes the bytes. | `G1UnauthorizedAccessTest.T23_deletedDocumentIsUnreachableEvenForItsOwner`, `G2RevocationTest.deletingTheDocumentEndsEveryGrantImmediately` | None known |
| **T24** | Admin over-reach or self-escalation | admin actions | Admins get MANAGE but no content without a grant, and cannot share a document with themselves. All admin actions are logged. | `G4OwnerOnlyTest.T24_adminCanManageButCannotReadContentWithoutAGrant`, `.T24_adminCannotGrantThemselvesAccess` | A malicious admin could share a document to an accomplice. This is visible in the ledger. |
| **T26** | Reaching anything without signing in | all routes | `anyRequest().authenticated()` (deny by default). The API returns 401, pages redirect to login. | `G1UnauthorizedAccessTest.unauthenticatedApiCallsGet401`, `.unauthenticatedPageRequestsAreSentToLogin`, `AccountSecurityTest.publicPagesArePublicAndEverythingElseNeedsASession` | None known |
| **T27** | A future route added without an authorization check | the codebase | `StrangerSweepTest` lists every mapped route containing `{docId}` and fails the build if one is missing from its attack table. | `StrangerSweepTest.everyRouteThatTakesADocumentIdIsInTheSweepTable` | None known |

## Accounts and sessions

| ID | Threat | Control | Tests | Residual risk |
|---|---|---|---|---|
| **T08** | Mass assignment: sign up with `role=ADMIN` | `SignupForm` has no role field. The only admin comes from env vars at startup (`AdminBootstrap`). | `AccountSecurityTest.T08_signupCannotChooseItsOwnRole` | None known |
| **T09** | Password guessing or credential stuffing | BCrypt cost 12. `LoginThrottle` allows 5 failures per 15 min per email+IP, and 20 per email from any IP. The error message is generic. Every failure is logged. | `AccountSecurityTest.T09_repeatedFailuresLockTheAccountForThisAddress`, `.passwordsAreStoredOnlyAsBcryptHashes` | Throttle state is in memory and resets on restart. An attacker can lock a victim out for 15 minutes. |
| **T10** | Session fixation or hijacking | Session id changes at login. Cookie is HttpOnly and SameSite=Lax; in prod also Secure with the `__Host-` prefix. 30-minute idle timeout, invalidated on logout, cookie-only tracking. | `AccountSecurityTest.T10_theSessionIdChangesAtLogin`, `.T10_logoutDestroysTheServerSideSession` | A stolen cookie works until timeout or logout. |
| **T11** | CSRF: another site makes a signed-in user share or delete | Spring Security CSRF tokens on every state-changing request, forms **and** API. | `AccountSecurityTest.T11_stateChangingRequestsWithoutACsrfTokenAreRejected` | None known |
| **T22** | Account enumeration | Login gives the same error and the same timing for unknown email and wrong password. | `AccountSecurityTest.theSameGenericErrorForUnknownEmailAndWrongPassword` | **Accepted:** sign-up ("already exists") and sharing ("no account uses that email") reveal whether an email is registered, for usability. |

## Content and browser attacks

| ID | Threat | Control | Tests | Residual risk |
|---|---|---|---|---|
| **T12** | Stored XSS via a file name, or an uploaded HTML/SVG file run on our origin | Thymeleaf `th:text` everywhere (no `th:utext`). CSP `script-src 'self'` with no inline script. HTML, SVG and XML are refused by magic-byte detection. Downloads are `application/octet-stream` + `attachment` + `nosniff`. | `UploadSafetyTest.T12_*`, `SecurityHeadersTest.pagesAndApiResponsesCarryTheSecurityHeaders` | None known |
| **T13** | Hostile files: type spoofing, huge files, decompression or PDF bombs | 10 MB limit (container and inspector). Tika type detection, and the extension must match. Image size is checked before decoding. PDF pages, DPI and pixels are capped. Render failure gives "preview unavailable". | `UploadSafetyTest.T13_extensionMustMatchTheRealContent`, `.T13_oversizedAndEmptyFilesAreRejected` | Rendering a complex PDF still costs CPU (bounded by the caps). |
| **T14** | NoSQL operator injection (`{"$ne":null}`) | Typed `Criteria` queries only, never built from strings. DTO fields are plain strings, so a JSON object becomes a 400. Ids are regex-validated before any query. | `UploadSafetyTest.T14_operatorInjectionInJsonIsRejected`, `G1UnauthorizedAccessTest.T01_guessedChangedOrMalformedIdsAreRefusedExactlyLikeMissingOnes` | None known |
| **T19** | Header injection through a crafted file name | Control characters are stripped at upload. `Content-Disposition` is built by Spring's encoder (RFC 6266 / 5987). | `UploadSafetyTest.T19_aCraftedFileNameCannotInjectResponseHeaders` | None known |
| **T20** | A browser or proxy cache keeps a copy after revoke | `Cache-Control: no-store` on every authenticated response and download. | `UploadSafetyTest.downloadsAreAttachmentsThatBrowsersWillNotRenderOrCache`, `SecurityHeadersTest.pagesAndApiResponsesCarryTheSecurityHeaders` | A file the user already downloaded legitimately stays on their disk (inherent). |
| **T25** | Clickjacking the share or revoke buttons | `frame-ancestors 'none'` and `X-Frame-Options: DENY`. | `SecurityHeadersTest.pagesAndApiResponsesCarryTheSecurityHeaders` | None known |
| **T21** | Secrets leaking (keys in git, stack traces) | Only environment variables are used, and `.env` is gitignored. `ProdSecretsGuard` and `LedgerMac` refuse to start with a missing or weak key. Errors never include stack traces or messages. | `LedgerMacTest.aMissingOrShortKeyStopsTheApplication` | Whoever controls the host's environment controls the key. |

## Audit trail (G5)

| ID | Threat | Control | Tests | Residual risk |
|---|---|---|---|---|
| **T15** | Editing or deleting events through the app | `AuditLedger` is the only class that touches `ledger_events`, and it only inserts. No route can modify events (405). `ArchitectureTest` forbids update or delete calls in the ledger package. | `G5LedgerTest.T15_noRouteCanChangeOrDeleteAnEvent`, `.T15_theLedgerClassOffersNoWayToChangeHistory`, `ArchitectureTest.theLedgerOnlyEverInserts` | None known |
| **T16** | Editing, deleting or forging events directly in MongoDB | An HMAC-SHA256 chain (`LedgerMac`) whose key lives outside the database. `verify()` names the first broken event, shown to admins on the dashboard and ledger page. | `G5LedgerTest.T16_editingAStoredEventIsDetected`, `.T16_deletingAStoredEventIsDetected`, `.T16_aForgedEventWithoutTheKeyIsDetected` | (1) Deleting the **newest** events cannot be detected from the chain alone. (2) Someone with both database access and the key could rewrite history. **Hardening:** give the app's Atlas user a custom role with only `find` and `insert` on `ledger_events`. |
| **T17** | Gaps, duplicates or double-logging | `seq` is the `_id`, so it is unique. A JVM lock serializes appends. State change and event share one transaction. VIEW and DOWNLOAD are logged before bytes are sent, and fail closed. Login is logged in the form-login handlers, which run once, not event listeners. | `G5LedgerTest.everyDocumentActionWritesExactlyOneEventWithWhoWhatWhichAndWhen`, `.loginWritesExactlyOneSuccessEvent`, `.aRefusedAttemptWritesOneDeniedEventAndNoAccessEvent`, `.T17_concurrentAppendsStayGapFreeAndVerifiable`, `StrangerSweepTest.aStrangerIsRefusedWith404OnEveryDocumentRoute` (exactly one ACCESS_DENIED per attempt) | Without transactions (local standalone mongod only) a crash between the two writes could leave a change unlogged. Production uses transactions. |
| **T18** | Reading someone else's audit trail | A document trail needs MANAGE. "Activity" is scoped to my documents and my actions. The full ledger is admin-only (URL rule **and** service check). | `G5LedgerTest.T18_onlyTheOwnerOrAnAdminCanReadADocumentsTrail`, `.T18_onlyAdminsCanReadTheWholeLedger`, `.activityPageShowsMyEventsButNotOtherPeoplesDocuments` | None known |

## Testing the deployed system

The unit and integration tests above run in-process against a real MongoDB. `LiveAttackSuiteTest` repeats the core attacks over HTTPS against the deployed app. It covers:
- stranger on every route;
- VIEW trying to download;
- grant IDOR;
- revoke in an open session;
- exactly-once trail counts;
- deleting the trail.

```bash
./mvnw test -Dtest=LiveAttackSuiteTest -Dtv.target=https://YOUR-DEPLOYMENT-URL
```

Only run it against your own deployment.
