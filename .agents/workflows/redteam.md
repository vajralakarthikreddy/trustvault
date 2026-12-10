---
description: Attack review of the current code against G1-G5 (read-only)
---

1. Switch roles: you are an attacker holding an ordinary account (mallory). Read the actual Java code, not the docs.
2. For each gate G1 to G5, list every route, service method or query that could let mallory reach, keep, or hide access.
3. For each finding give:
   - file:line;
   - the exact HTTP request you would send;
   - the severity;
   - the failing test to add (name it with a threat id from THREATS.md).
4. Check that every route containing {docId} is in StrangerSweepTest.ROUTES.
5. Do NOT modify any code. If a gate has no findings, say exactly what you checked.
