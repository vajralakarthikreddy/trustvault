# PROMPTS.md — How I Used AI on TrustVault

## 1. Tools Used

- **Claude (claude.ai):** Used for security architecture guidance, full-code generation, debugging assistance, UI design, colour palettes and application icon concepts.
- **Google Antigravity 2.0:** Used to open the generated project. On my Windows machine, it displayed only the agent screen without an editor or terminal, so I performed builds, tests and application execution through Windows PowerShell.

### How I Verified the Application

I did not treat AI-generated code as automatically correct. I verified the implementation through:

- Running the Maven test suite using `mvnw test`.
- Compiling and running the application locally.
- Connecting the application to MongoDB Atlas.
- Reviewing security-critical classes, including `Gatekeeper`, `AuditLedger` and `SecurityConfig`.
- Investigating test failures and deciding whether the problem was in the application or the test itself.

The final recorded test result was **86/86 tests passed, BUILD SUCCESS** (re-run after the theme change).

---

## 2. How I Worked

Before generating the application, I asked AI to prepare a strict development guide containing always-on rules and phase-wise prompts.

The purpose was to establish the security architecture before writing code.

The main design decisions were:

1. **Centralised authorisation:** A single `Gatekeeper` class should control document access decisions.
2. **No cached permissions:** Permissions must be checked against the database on every document request so that revocation takes effect on subsequent requests.
3. **VIEW permission:** Users with VIEW access should receive watermarked previews rather than original downloadable files.
4. **Append-only audit trail:** Security-relevant actions should be recorded in an HMAC-SHA256 hash-chained audit ledger.
5. **Security testing:** Every new document-ID route should also be covered by a stranger-sweep test to check for unauthorised access.

After establishing these rules, I used AI to generate the complete Spring Boot implementation. I then compiled and tested it myself, investigated each failure with the AI's help, and verified every fix by re-running the full test suite.

---

## 3. Prompt and Problem Log

### P-01 · 2026-12-07 23:24 · Security Design Guide

**What I asked:**

I requested a strict development guide and phase-wise prompts to build TrustVault using Java, Spring Boot and MongoDB, satisfying all five security guarantees (G1–G5). I also requested a professional white-and-blue dashboard design.

**What AI produced:**

- A rules file for `.agents/rules/`.
- Eight phase-wise development prompts.
- A watch-list of common security mistakes that AI coding tools might introduce.

**What I learned and applied:**

I used the guide to establish the application's security architecture before generating code. One important rule was that every new `{docId}` route must be included in a stranger-sweep test.

This helped me focus on server-side security instead of relying on frontend restrictions.

### P-02 · 2026-12-09 22:11 · Full Application Generation

**What I asked:**

I requested the complete TrustVault implementation as a ZIP file based on the previously established security design.

**What AI produced:**

A Spring Boot 4.1, Thymeleaf and MongoDB application containing approximately 90 source files and 14 test classes, along with:

- `THREATS.md`
- `README.md`
- Render deployment configuration.
- EC2 deployment files.
- Authentication, document management, sharing and audit functionality.

**What was wrong and what I changed:**

The generated code had not been compiled or executed by the AI. It had only undergone syntax and import checks. The AI explicitly stated that it could not perform a real Maven build or test run in its environment because it could not access Maven Central.

I also noted a difference between the original design and the generated implementation, which the AI had documented in the README.

The design guide specified Spring Session backed by MongoDB, but the generated application used in-memory servlet sessions because the AI could not verify the required library coordinates for Spring Boot 4.1.

**Impact of this decision:**

- Users are signed out when the application restarts.
- Session persistence across restarts is not available.
- Document permissions remain database-backed and are checked on each request.

This trade-off is documented in the README under Known Limitations.

**My contribution:**

I accepted this as a documented implementation trade-off rather than assuming the original design had been followed exactly. I then performed the actual compilation and testing on my Windows machine.

### P-03 · 2026-12-10 19:30–20:10 · Connecting MongoDB Atlas

**Problem encountered:**

The application could not initially connect to the MongoDB Atlas database.

There were three setup issues:

1. The free cluster had been automatically paused, so I resumed it.
2. I did not know the database user's password, so I reset it under Database & Network Access.
3. The Atlas connection string did not contain a database name.

**What I changed:**

I added `/trustvault_dev` to the connection string so that the application would use the intended database instead of the default `test` database.

**What I learned:**

I learned that database connectivity is not just about writing the correct connection code. Cluster availability, database credentials and connection-string configuration must also be correct.

### P-04 · 2026-12-10 23:01 · JAVA_HOME Configuration

**Problem encountered:**

Running `mvnw spring-boot:run` failed with the error:

`JAVA_HOME environment variable is not defined correctly`

**What I did:**

I installed Eclipse Temurin JDK 21 and configured the `JAVA_HOME` environment variable on Windows.

I then retried the Maven command.

**What I learned:**

A project can have correct source code and still fail to build because of an incorrect local development environment.

### P-05 · 2026-12-10 23:10 · First Successful Application Run

**Result:**

The application compiled successfully on the first actual build.

It also:

- Connected successfully to MongoDB Atlas.
- Applied migration V001 for database indexes.
- Applied migration V002 for the audit ledger genesis.
- Created the administrator account using environment variables.

**What I learned:**

This was the first confirmation that the generated application could compile and start in my actual development environment. However, successful startup alone did not prove that all security requirements were working correctly.

I continued with the automated test suite.

### P-06 · 2026-12-10 23:33 · AI-Generated Security Configuration Bug

**Initial test result:**

83 out of 86 tests passed.

Three tests failed. Two were caused by an authentication entry-point configuration issue (below); the third is described in P-07.

**What was wrong:**

In `SecurityConfig`, the AI registered the API's 401 authentication entry point using `defaultAuthenticationEntryPointFor` before form login registered its own entry point.

Spring Security fell back to the first registered entry point for certain requests.

As a result, an unauthenticated page request without an `Accept: text/html` header received HTTP 401 instead of a redirect to the login page.

Browsers normally send the HTML accept header, which is why the issue was not immediately visible during normal browser usage.

**How it was identified:**

The following tests exposed the problem:

- `G1UnauthorizedAccessTest.unauthenticatedPageRequestsAreSentToLogin`
- `AccountSecurityTest.publicPagesArePublicAndEverythingElseNeedsASession`

Both expected a 3xx login redirect but received 401.

**What changed:**

An explicit `LoginUrlAuthenticationEntryPoint("/login")` was added for non-API requests, after the API rule.

**Who did what:** the failing tests showed the problem; Claude explained the cause and gave me the change; I applied it, re-ran the full suite, and checked why the fix is correct.

**Security impact:**

The original behaviour still refused unauthenticated access, so it was not an authorisation bypass. However, the response behaviour was inconsistent.

The correction made browser and non-browser page requests behave consistently.

**What I learned:**

AI-generated security configuration can appear correct while still behaving unexpectedly in edge cases. Testing different request types is important.

### P-07 · 2026-12-10 23:33 · Session-Fixation Test Simulation Issue

**What was wrong:**

`AccountSecurityTest.T10_theSessionIdChangesAtLogin` failed because the session ID remained `"1"` before and after login.

The test reused an existing session but did not indicate that the request contained the corresponding session cookie through `requestedSessionId`.

As a result, Spring Security did not have the same browser-session scenario to rotate.

**What changed:**

The test request now sets:

- `requestedSessionId`
- `requestedSessionIdValid`

This makes the test better represent a browser sending an existing session cookie.

**Who did what:** the failing test showed the problem; Claude explained the cause and gave me the change; I applied it, re-ran the full suite, and checked why the fix is correct.

**What remains to be verified:**

I still need to confirm on the live application that the session cookie value changes after sign-in, using browser developer tools or an appropriate live security test.

**What I learned:**

A test must accurately simulate real browser behaviour. Otherwise, a test failure can be caused by an incorrect test setup rather than a production-code defect.

### P-08 · 2026-12-10 23:51 · Incorrect Redirect Pattern in an AI-Written Test

**What was wrong:**

A test used:

`redirectedUrlPattern("**/login")`

The pattern did not correctly match the `/login` path because the Ant-style path pattern needed to start with `/`.

**What changed:**

The pattern was corrected to:

`"/**/login"`

**Who did what:** the failing test showed the problem; Claude explained the cause and gave me the change; I applied it, re-ran the full suite, and checked why the fix is correct.

**What I learned:**

Not every failing test indicates a bug in the application. It is important to understand what the test is asserting before changing production code.

### P-09 · 2026-12-10 23:55 · Final Maven Test Result

**Result:**

86 out of 86 tests passed.

`BUILD SUCCESS`

This was an important milestone because the application had moved beyond AI-generated source code and had successfully passed my local automated test suite.

The failures were reviewed individually rather than blindly changing code until the tests passed.

### P-10 · 2026-12-10 23:56 to 2026-12-11 00:07 · UI Theme and Application Icon

**What I asked:**

I requested formal but distinctive application colours and a new TrustVault application icon.

**What AI produced:**

- Four colour palette options.
- Four icon concepts.
- Contrast-ratio checks for the proposed colour combinations.

**What I selected:**

I selected the **Ink and Brass** palette and the **chain-link icon**.

The chain-link design represents the hash-chained audit ledger, which is one of the central security features of TrustVault.

The contrast checks reported that all text combinations met the 4.5:1 target, with the lowest reported ratio being 5.1:1.

**What was wrong:**

The first icon version had a visible notch where the two links crossed.

The AI noticed this in its own rendered preview and corrected it before giving me the final icon.

**How I applied the changes:**

Downloading files from the chat did not work reliably in my environment, so I applied the changes using PowerShell scripts.

The scripts the AI gave me used `[IO.File]::WriteAllText` because PowerShell 5.1's `Set-Content` can introduce a UTF-8 byte-order mark, which may interfere with Java source compilation in some circumstances.

**What I learned:**

I learned that visual output also requires inspection. A design that looks correct in a prompt or description may contain visible defects in the rendered result.

---

## 4. Security Review and Independent Verification

Before submitting, I reviewed the main security components to understand how the implementation addressed the TrustVault requirements.

| Component | What I reviewed |
|---|---|
| `Gatekeeper.java` | Server-side document ownership and permission checks. |
| `SharingService.java` | Sharing, revocation and ownership restrictions. |
| `AuditLedger.java` | Audit-event recording and hash-chain behaviour. |
| `LedgerMac.java` | HMAC-based integrity protection. |
| `SecurityConfig.java` | Authentication, session configuration and request security. |

I focused on the following security requirements:

- G1: Unauthorised users must not be able to access private documents.
- G2: Revoked permissions must be rejected on subsequent requests.
- G3: VIEW and DOWNLOAD permissions must be enforced on the server.
- G4: Only owners or authorised administrators should manage documents.
- G5: Audit events must be recorded and protected against modification.

I learned that the HMAC chain detects edited, deleted or forged events, but its protection depends on keeping the key outside the database, and on its own it cannot detect deletion of the newest events.

A passing test suite is evidence for the tested cases, not proof that every possible attack has been eliminated.

---

## 5. Deployment Verification

**Status: Pending final deployment verification.**

The local application was successfully built, connected to MongoDB Atlas and tested.

The remaining deployment work must be verified against the actual hosted application.

I will document:

- The deployment platform and application URL.
- MongoDB Atlas connectivity in the deployed environment.
- Environment-variable and secret configuration.
- Deployment errors and the corrections made.
- Live authentication and authorisation checks.
- Direct document URL and document-ID access attempts.
- Revocation behaviour after sharing is removed.
- Audit-log integrity checks.

I will update this section with the actual results rather than claiming that unperformed deployment tests have passed.

---

## 6. What I Learned

This project taught me that generating code is only one part of software development.

The most important lessons were:

1. **AI-generated code needs verification.** Even a complete implementation can contain configuration mistakes that are visible only during compilation or testing.

2. **Security must be enforced on the server.** Hiding buttons or restricting frontend navigation cannot prevent someone from directly calling an API.

3. **Testing edge cases matters.** The authentication configuration issue was discovered through automated tests rather than ordinary browser usage.

4. **Tests can also be incorrect.** The session-fixation and redirect-pattern issues taught me to understand test failures before deciding whether to change application code or test code.

5. **Security decisions involve trade-offs.** The in-memory session implementation demonstrated how a deviation from the original architecture can affect application behaviour even when document permissions remain database-backed.

6. **Documentation is part of engineering.** Recording AI mistakes, design changes, limitations and verification results makes the development process more transparent.

### Final Reflection

Initially, I thought the main challenge was using AI to generate a complete secure document-sharing application. During development, I realised that the more difficult part was checking whether the generated application actually followed its security design.

The AI helped me accelerate architecture planning, code generation, debugging and UI design. However, I had to take responsibility for understanding the generated implementation, investigating failures, applying and verifying corrections, and validating the results.

The most valuable lesson from TrustVault was that AI can help build software faster, but it cannot replace engineering judgement, security review and proper testing.

**My approach throughout this project was to use AI as a development assistant, not as a substitute for verification.**