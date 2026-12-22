# UgaInsurance — Development Plan (v0.5, 18 Dec 2026)

Based on: *Software Requirements Specification v1.6* and *Software Design Document (Core) v1.6*
(both 18 Dec 2026) and the diagrams in `docs/UML/`.

**Target:** at least **80% functional by Saturday 2 January 2027**, measured as **≥ 47 of the 58
Must functional requirements** working and demonstrated through use cases UC-01 to UC-08.
**Team:** Claude writes most of the code module by module; Shadrack runs it, reviews it and signs off
each day's demo. **Apps:** Spring Boot API, Expo client app (Android + browser for demos), React
staff dashboard.

**How to use this file:** section 4 is the day-by-day plan; Appendix A lists all 125 requirement IDs
with the day that delivers them. Tick items off as they pass their check.

---

## 1. What is in the folder today

| Item | Content |
|---|---|
| SRS v1.6 (42 pp) | 88 functional requirements in 8 modules (A, L, P, M, C, N, AI, S), 58 Must; NFRs; 8 use cases; verification table |
| SDD v1.6 (75 pp; .docx is v1.5) | Modular monolith, 16 API modules, state machines, `/v1` endpoints, algorithms, security, rollout; change lists in 3.8–3.12 |
| `docs/UML/` | Component (16 modules), deployment, use case, class, ERD ×2, state ×2, 7 sequence, 12 activity, 4 flowcharts (the redrawn data flow diagrams are in the SDD) |
| Code | Day 1 done: API skeleton, schema V1–V10 (41 tables), shared groundwork, SMS, CI, app shells |

## 2. Architecture (as designed, kept for the two weeks)

```
Expo client app (TS, SQLite offline)          React staff dashboard (TS)
                 \                              /
                  ──── REST /v1, JSON over HTTPS ────
                                 │
       Spring Boot 4 modular monolith (Java 21, Maven) + scheduled jobs
  Accounts · Content · Learn · Applications · Payments · Claims · Notifications
  Files · Audit · Configuration · Privacy · Questions · Complaints · Staff & roles
  Reconciliation · Reports
                                 │
      PostgreSQL 16 + PostGIS · MinIO (S3) · Keycloak (staff OIDC)
      Mock adapters: SMS gateway, MTN MoMo, Airtel Money (same interfaces as the real ones)
```

## 3. Repository layout and tools

```
ugainsurance/
├── api/                  Spring Boot 4.x, Java 21, Maven, Spring Modulith
├── dashboard/            React + Vite + TypeScript + TanStack Query + a component library (Mantine)
├── mobile/               Expo + TypeScript + expo-router + expo-sqlite + SecureStore
├── infra/                docker-compose: postgis, minio, keycloak (realm with the 7 roles + demo staff)
├── docs/                 SRS, SDD, UML (moved here)
└── .github/workflows/    CI: mvn verify, dashboard build, mobile type-check
```

Inside `api/`, code is organised by module, with layers inside each module
(`claims/api`, `claims/application`, `claims/domain`, `claims/infrastructure`). Other modules call
only a module's service interface; a Spring Modulith test enforces it.

Tools: Flyway (whole schema from the ERD on Day 1), springdoc-openapi (Swagger UI for demos and
for generating the TypeScript client), JUnit 5 + Mockito + MockMvc + Testcontainers, ShedLock for
jobs, Argon2id (Spring Security) for PINs.

## 4. Two-week build plan

### Scope rules
1. **Must first.** A Should item is built only when it costs under an hour or comes free with a Must.
2. **Mock outside services, keep the interfaces.** Each external service sits behind an adapter
   interface, so the real provider can be plugged in after the deadline without touching modules.
3. **Each day ends with a demo and a commit.** Shadrack runs the day's flow; anything broken is
   fixed first thing the next day.
4. **Cut line:** Day 9 work is the first to drop if earlier days overrun. Days 1–8 alone deliver
   47 Musts, just over the 80% line (47 of 58 = 81%).

### What is mocked or deferred (and why it is safe)
| Real thing in the SDD | For the two weeks | After the deadline |
|---|---|---|
| SMS gateway | **EgoSMS adapter built** (as in Mama Care). Mock outbox until credentials are set; real SMS only to allow-listed numbers outside production | Production credentials and the insurer's approved sender name |
| MTN MoMo / Airtel Money | `MockMobileMoney` simulates the prompt: approve / reject / no answer, then sends a **signed** callback; status check endpoint | Sandbox, then live merchant accounts |
| Push service (FCM) | In-app notifications only | FCM adapter (now in the SDD context diagram) |
| OIDC provider | Keycloak in docker-compose (one realm, 7 roles, 2FA optional in dev), with a hosted-domain claim so the FR-S-19 domain check runs locally | The insurer's Google Workspace, Microsoft Entra ID or other OIDC provider (6.6-iii, viii) |
| Virus scan | Stub marks files clean | ClamAV or chosen scanner |
| Object storage (S3) | **Decided Day 5:** local disk behind the `FileStore` interface (MinIO no longer publishes community images), signed 15-minute links served by the API | Insurer's S3-compatible storage |
| Key management | AES-256-GCM keys from environment variables (separate health key) | KMS (6.6-vi) |
| Row-level security | `insurer_id` on every table + filter in every repository query; one demo insurer | PostgreSQL RLS policies |
| Redis | Not used: rate limits in the database, cards cached on the phone | Redis cache and limits |
| Prometheus/Grafana | Actuator health only | Monitoring and alerts |
| NIRA, AI assistant, translations, USSD | Not built | Later phases |

### Day by day
Proposed dates skip Sun 20 Dec, 25–27 Dec and 1 Jan. Adjust as needed.

| Day | Date | Build | Demo at end of day |
|---|---|---|---|
| 1 ✅ | Fri 18 Dec (done early) | Git repo, monorepo, docker-compose (postgis, keycloak; S3 store moved to Day 5), Spring Boot skeleton with all 16 module packages, **full Flyway schema from both ERDs**, insurer_id everywhere, error format (ProblemDetail with `code`/`field`), Idempotency-Key filter, hash-chained audit log, state-change recorder, OpenAPI, CI. Expo and dashboard shells calling `/v1/health`. | `docker compose up`; Swagger UI; both apps load |
| 2 ✅ | Mon 21 Dec (done 18 Dec) | **Accounts and security:** SMS code (6 digits, 5 min, 5 tries, 3 resends/h), 4-digit PIN (Argon2id + pepper), client JWT (15 min) + rotating refresh (30 days), new-device check, **PIN reset** (SMS code to the registered number, then a new PIN; other devices signed out), **fingerprint unlock** (expo-local-authentication; the PIN still works), privacy summary + consents with notice version, re-consent. Staff via Keycloak: two issuers, 7 roles, approval limits; **sign-in check on the server (FR-S-19):** verified email in the insurer's domain, person found by `idp_subject` (never by email), otherwise *No access yet*. **Health-data permission check** (FR-S-18) as one shared rule used by later queues. Mobile (Figma 57, 07, 07b, 30, 08a/08, 38, 37, 37b, 37c): language, phone + code, name, privacy, consent, PIN, login, forgot PIN. Dashboard: *Sign in with your organisation account*, *No access yet*. | Register on the phone; staff sign in by role; wrong-domain account refused |
| 3 ✅ | Tue 22 Dec (done 18 Dec) | **Content:** products, content versions (Draft → In review → Approved → Published → Retired), cards (≤ 60 words, clause refs, critical flag), checks (≥ 3), covered/not-covered conflict flag, editor ≠ approver, published version frozen. **Approval service** (requester ≠ approver, limits). Dashboard: content editor and approval screens. Seed one real motor product. | Editor writes, compliance approves, version published |
| 4 ✅ | Wed 23 Dec (done 19 Dec) | **Learn:** catalogue by category, contents screen, card reader one at a time with resume, checks with explanation, Read % and Understood x/y, finish screen (scores, three points, Apply / Save / Ask), rights cards, full policy wording link, anonymous time-per-card, offline cache of opened cards. | UC-01 on the phone, offline too |
| 5 ✅ | Thu 24 Dec (done 19 Dec) | **Applications:** proposal form from insurer-defined fields (JSON schema), material-fact notices, draft save, uploads to MinIO with 15-min links, photo time + GPS, application state machine (12 states), underwriter queue, request info (clock pauses), quote (insured summary, terms, frequencies, validity), decline → *Decline awaiting approval* → second underwriter, application status screen, health answers encrypted + `staff_permission`; **beneficiaries step** (`PUT /applications/{id}/beneficiaries`, shares total 100, FR-P-14); applications with health content go only to permitted underwriters, hidden for others (FR-S-18). Seed product: the Funeral Cover demo, figures marked illustrative. | UC-02 and UC-06 |
| 6 ✅ | Mon 28 Dec (done 20 Dec) | **Sign and pay:** one-screen summary, confirmation with content version, SMS signing (5 min, version-bound, 3 tries, 30-min lock), quote frozen, mock mobile money with signed callback + status check, payment states (Initiated / Pending / Successful / Failed / Timed out), policy activation in one transaction, receipt in app + SMS, payment history and breakdown, failed-payment screen with retry. Reconciliation job. | UC-03: a test policy bought end to end |
| 7 ✅ | Tue 29 Dec (done 20 Dec) | **Claims:** claim guide (deadline from incident date, checklist per type), report claim with Idempotency-Key and client draft ID, late flag, photos + documents, claim state machine (9 states), staff claims queue, request documents (clock pauses), assessment, approve with amount + excess (above limit → claims manager approval), decline citing clause → second officer, adjuster findings, messages (typed sender); claims with health content only for permitted officers (FR-S-18); beneficiaries shown on the claim. | UC-04 and UC-07 |
| 8 ✅ | Wed 30 Dec (done 21 Dec) | **Offline and follow-up:** encrypted offline claim draft on the phone + sync; stage tracker with written reasons; review request within 30 days + complaint route; notifications (SMS mock + in-app; no IDs or health data; retry twice then in-app); jobs: SMS retry, quote expiry, overdue claims, auto-close after 30 days, instalment reminders + grace / pause / cancel; waiting board with time waited. | UC-05; offline claim synced after airplane mode |
| 9 ✅ | Thu 31 Dec (done 21 Dec) | **Insurer operations (cut line):** client list + record with reason logged (full ID needs a further reason), audit log search, data requests (copy / correction / deletion + letter; copy includes health data and goes out as an SMS download link; a health correction is routed to a permitted underwriter or claims officer), complaints queue with reply-by and escalation, CSV export for the core system, staff roles/limits screen and *See health answers* permission with second-administrator approval, sign-in provider settings (change needs a second administrator), finance view (payments, failed payments, manual matching), products/claim types/payment rules editable from the dashboard. | UC-08 plus the ops screens |
| 10 ✅ | Sat 2 Jan (done 22 Dec) | **Finish:** end-to-end tests for Learn, Apply, Pay, Claim; fix list from the week; demo seed data; README with run steps and the requirement checklist; demo script for UC-01 to UC-08; count of Musts delivered. | Full demo to the supervisor |

### Expected result
If Days 1–9 land, **54 of 58 Musts** work in full (93%). *Counted by `scripts/must-count.py` after Day 10: 53 of 58 in full, because FR-N-01 and FR-S-11 turned out partial.* The other four: FR-N-01 has SMS and
in-app messages but no push, FR-S-10 has only the main items editable, FR-S-16 has no refunds, and
FR-M-07 (renewal offers) was to wait, and was built on 22 Dec, making 54. If Day 9 is cut, the count is **47 of 58,
81%**, so Day 9 should be cut only in part: client record, data requests and complaints
first. Appendix A has the exact mapping.

## 5. After the deadline (rest of version 1)
1. Real integrations: SMS gateway, MTN and Airtel sandboxes then live, FCM, the insurer's OIDC.
2. Security hardening: PostgreSQL RLS, KMS, certificate pinning, fingerprint unlock, virus
   scanning, external security review, DPIA.
3. Remaining Musts: the rest of FR-S-10 and FR-S-16 (refunds).
4. NFR verification: 3G and 2 GB phone tests, load test of 200 users, WCAG check, backup and
   timed restore, monitoring.
5. Should and Could items, AI assistant, translations.

## 6. Document conflicts and later decisions

### Settled in v1.3

| # | Conflict | Settled as | In the build |
|---|---|---|---|
| 1 | SMS retries | Twice within 1 hour, then in the app | Day 8 SMS retry job |
| 2 | PIN length | 4 digits | Day 2, `^\d{4}$` + Argon2id |
| 3 | Staff roles | Seven | UNDERWRITER, CLAIMS_OFFICER, CLAIMS_MANAGER, CONTENT_EDITOR, COMPLIANCE_OFFICER, FINANCE_OFFICER, ADMINISTRATOR |
| 4 | Payment timeout | Failed = provider said no; Timed out = no answer in 10 min | Day 6 payment states |
| 5 | Decline state | *Decline awaiting approval* | Days 5 and 7; `POST /staff/approvals/{id}/approve · /reject` |
| 6 | Staff login | OIDC, no staff passwords stored | Day 2, Keycloak |
| 7 | Permissions | Finance column; health answers per person | Day 5 `staff_permission` |
| 8 | Component diagram | 16 modules | Day 1 packages |

Also closed in the re-issued SDD 1.3 (3.9 viii): approvals above a limit keep the claim in Under
assessment; `staff_permission` table (grants approved by a second administrator); Withdrawn from
any state before Signed; `staff_users.idp_subject`.

### Added in v1.4–v1.6
| Version | Change | In the build |
|---|---|---|
| 1.4 | FR-S-19: staff sign-in accepted only for a verified email in the insurer's domain (Google: `hd` claim, checked on the server), person found by provider user ID, else *No access yet*; no password, backup-code or reset screens | Day 2 |
| 1.4 | FR-S-18: health data defined (health answers, medical documents, illness/injury/treatment claim details); only permitted underwriters and claims officers see or decide it | Day 2 (rule), Days 5 and 7 (queues) |
| 1.4 | FR-S-13: data-request copy includes health data, sent as an SMS download link; compliance officer has no health permission, so health corrections go to a permitted officer | Day 9 |
| 1.4 | Google Workspace and Microsoft work accounts both work through OIDC; personal Google accounts are not allowed | Provider settings, Day 9 |
| 1.5 | Typed actors on `claim_events` and senders on `messages`; `policies.client_id` tied to the confirmation; `beneficiaries` table and FR-P-14 | **Done:** V10 migration |
| 1.6 | Data flow diagrams redrawn; Funeral Cover screens are an illustrative demo (UGX 5,000,000 cover, UGX 24,000 premium, 48-hour payout, 3-month exclusion are placeholders) | Seed data marked as demo |
| 1.6 | Open item 6.6-x: how the API registers with the OIDC provider | Proposed answer: the API needs no registration; it only validates tokens (issuer, audience, signature). The dashboard is a public client using PKCE with no secret, as the Keycloak realm already has it |

Not designed yet (SDD 6.6-ix): changing beneficiaries after the policy starts, and covered persons.
Not validated yet: roles and approval limits with the Insurance Training College supervisors, so
limits are kept as data in `role_permission`, never in code.

### Build notes
- Every table has `insurer_id`, even where the ERD leaves it out (e.g. `approval`, `complaint`).
- One approval service handles every second-person action: declines, approvals above a limit,
  cancellations, large refunds, role and limit changes, `staff_permission` grants.
- Two token issuers: our API issues client tokens after phone + PIN; Keycloak issues staff tokens.
  `JwtIssuerAuthenticationManagerResolver` accepts both; client tokens never reach staff endpoints.
- A 4-digit PIN has only 10,000 values, so a pepper (secret key outside the database) is added on
  top of Argon2id. Worth one line in SDD 5.2.1.
- Errors: `ProblemDetail` with `code` and `field`, matching SDD 3.4.3.
- Lists use cursor (keyset) paging. IDs are UUIDs; public IDs use prefixes such as `clm_`, `pol_`.
- GPS stored as PostGIS points (the postgis image is used from Day 1).

## 7. Risks to the deadline
| Risk | Response |
|---|---|
| A day overruns | Day 9 is the cut line; Day 10 has half a day of slack |
| Keycloak setup eats time | A ready realm export in `infra/`; if it fails, a dev-only staff token issuer behind the same roles for the demo |
| Expo offline storage on a real phone | Test on the phone from Day 2, not only in the browser |
| Review becomes the bottleneck | Each day's code is one module with a short summary of what to read first |
| Holiday days lost | Dates are a proposal; the order of days matters more than the dates |
| Supervisors change roles or limits | Limits and ceilings live in `role_permission`; a change is data, not code |

---

## Appendix A — Every SRS 1.6 requirement and when it is delivered

D1–D10 = build day; **Partial** = works in part (what is missing is noted); **Mock** = works
against a mock service; **Later** = after the deadline. M = Must, S = Should, C = Could.

### Accounts and consent (A)
| ID | Pri | Requirement (short) | When |
|---|---|---|---|
| FR-A-01 | M | Register with phone + SMS code; split names | D2 (Mock SMS) |
| FR-A-02 | M | Browse and read without an account | D4 |
| FR-A-03 | M | Log in with phone + PIN; optional fingerprint | D2 (fingerprint included) |
| FR-A-04 | M | Privacy summary, consents with notice version | D2 |
| FR-A-05 | M | Client requests copy / correction / deletion | D9 |
| FR-A-06 | S | Choose language; English fallback | Later (language field D2) |
| FR-A-07 | M | Staff sign in through OIDC (password, 2FA, resets at the provider); split names; role-limited | D2 |
| FR-A-08 | M | 4-digit PIN, mobile money PIN warning | D2 |
| FR-A-09 | M | Re-consent when the notice changes | D2 |
| FR-A-10 | S | Profile and settings | Later (sign out D2) |

### Learn (L)
| ID | Pri | Requirement (short) | When |
|---|---|---|---|
| FR-L-01 | M | Products by category; general or life | D4 |
| FR-L-02 | M | Key-facts card set + optional cards | D3, D4 |
| FR-L-03 | M | One card at a time; resume | D4 |
| FR-L-04 | M | Read % and Understood x of y | D4 |
| FR-L-05 | M | ≥ 3 checks; explanation after wrong answer | D3, D4 |
| FR-L-06 | M | Clause refs; full wording before signing and in My policies | D4, D6 |
| FR-L-07 | M | Rights cards | D4 |
| FR-L-08 | S | Glossary on tap | ✅ D5+ (built early: users met "excess" without an explanation) |
| FR-L-09 | S | Time per card against device ID | D4 |
| FR-L-10 | C | Videos and images | Later |
| FR-L-11 | S | Card parts a, b, c | Later |
| FR-L-12 | S | Contents screen | D4 |
| FR-L-13 | M | Finish screen | D4 |
| FR-L-14 | S | Questions to staff | Later |

### Apply (P)
| ID | Pri | Requirement (short) | When |
|---|---|---|---|
| FR-P-01 | M | Proposal form from insurer fields | D5 |
| FR-P-02 | M | Uploads; photos with time + GPS | D5 |
| FR-P-03 | M | Material-fact notices | D5 |
| FR-P-04 | M | Full quote incl. frequencies and approver | D5 |
| FR-P-05 | M | One-screen summary confirmed | D6 |
| FR-P-06 | M | Confirmation stores content version; signed quote frozen | D6 |
| FR-P-07 | M | SMS signing rules | D6 (Mock SMS) |
| FR-P-08 | S | Save draft application | D5 |
| FR-P-09 | S | Branch visit | Later (state exists D5) |
| FR-P-10 | S | SIM-swap pause | Later |
| FR-P-11 | M | Application stage; told when quote ready | D5 (in-app + Mock SMS) |
| FR-P-12 | M | Info requested; clock pauses | D5 |
| FR-P-13 | M | Decline needs second underwriter; plain reason | D5 |
| FR-P-14 | M | Beneficiaries: names, relationship, phone, share; total 100; frozen at signing; never in SMS/push | D5 (table done D1) |

### Payments (M)
| ID | Pri | Requirement (short) | When |
|---|---|---|---|
| FR-M-01 | M | Pay by MTN / Airtel prompt | D6 (Mock) |
| FR-M-02 | M | Cover starts only after confirmed payment | D6 |
| FR-M-03 | M | Receipt in app and by SMS | D6 |
| FR-M-04 | M | Payment history and breakdown | D6 |
| FR-M-05 | S | Frequencies, schedule, reminder 3 days before | D5 (frequencies), D8 (reminders) |
| FR-M-06 | M | Missed instalment: grace, pause, cancel | D8 |
| FR-M-07 | M | Renewal offer 30 days before end | D10 (built after the plan, 22 Dec; underwriter prices it) |
| FR-M-08 | M | Failed payment screen and retry | D6 |

### Claim (C)
| ID | Pri | Requirement (short) | When |
|---|---|---|---|
| FR-C-01 | M | Report by type, guided steps | D7 |
| FR-C-02 | M | Deadline and checklist first | D7 |
| FR-C-03 | M | Photos + documents; offline draft | D7, D8 |
| FR-C-04 | M | Stages visible | D7 |
| FR-C-05 | M | Written reason for delay or decline, with clause | D7, D8 |
| FR-C-06 | S | Messages with the officer | D7 |
| FR-C-07 | S | Settlement amount and excess; mobile money payout | Partial D7 (amounts; payout Later) |
| FR-C-08 | C | Testimonial | Later |
| FR-C-09 | S | Cover check while reporting | Later |
| FR-C-10 | M | Documents requested; clock pauses | D7 |
| FR-C-11 | M | Second officer for decline; manager above limit | D7 |
| FR-C-12 | M | Review within 30 days, complaint route | D8 |
| FR-C-13 | S | Risk signals | Later |
| FR-C-14 | S | Adjuster findings | D7 |

### Notifications (N)
| ID | Pri | Requirement (short) | When |
|---|---|---|---|
| FR-N-01 | M | SMS + push for payments, due, expiry, claim stages | **Partial** D8 (Mock SMS + in-app; push Later) |
| FR-N-02 | S | Reading reminders | Later |
| FR-N-03 | S | Policy change announcements | Later |
| FR-N-04 | M | No sensitive data in SMS; retry twice then in app | D8 |

### AI assistant (AI) — not built in the two weeks
| ID | Pri | Requirement (short) | When |
|---|---|---|---|
| FR-AI-01 | S | Answers from approved wording | Later |
| FR-AI-02 | S | Says when wording doesn't answer | Later |
| FR-AI-03 | M* | Refers outcomes to staff (Must only if built) | Later |
| FR-AI-04 | S | Conversations logged | Later |
| FR-AI-05 | C | Pre-fill a form | Later |

### Staff dashboard (S)
| ID | Pri | Requirement (short) | When |
|---|---|---|---|
| FR-S-01 | M | Underwriter review, info, quote, decide | D5 |
| FR-S-02 | M | Claims officer stages and decisions | D7 |
| FR-S-03 | M | Waiting board with time waited | D8 |
| FR-S-04 | M | Editors write, compliance approves, versions kept | D3 |
| FR-S-05 | M | Export for the core system | D9 (CSV) |
| FR-S-06 | M | Audit log of staff actions | D1 (writing), D9 (search) |
| FR-S-07 | S | Reading analytics screen | Later (data from D4) |
| FR-S-08 | S | Covered / not-covered conflict flags | D3 |
| FR-S-09 | S | Staff answer questions | Later |
| FR-S-10 | M | Products, rules, forms, claim types managed from dashboard | **Partial** D3, D5, D9 (messages, FAQ, branding screens Later) |
| FR-S-11 | M | Staff invites (72 h, start at provider sign-in), roles, limits, health permission; second administrator | **Partial** D9 (roles, limits, permission with a second administrator; invites are made in Keycloak, not built here) |
| FR-S-12 | M | Client record with reason logged | D9 |
| FR-S-13 | M | Data requests with letter; health corrections to a permitted officer | D9 |
| FR-S-14 | M | Complaints queue and escalation | D9 |
| FR-S-15 | S | Policies by state | D10 |
| FR-S-16 | M | Payments, failed payments, matching, refunds | **Partial** D9 (refunds Later) |
| FR-S-17 | S | Monthly reports | Later |
| FR-S-18 | M | Health data defined; only permitted officers see or decide it | D2, D5, D7 |
| FR-S-19 | M | Staff sign-in: verified email in insurer's domain, linked provider user ID | D2 |

### External interfaces (EIR)
| ID | Pri | Requirement (short) | When |
|---|---|---|---|
| EIR-01 | M | Collect premiums via MTN / Airtel | D6 (Mock) |
| EIR-02 | M | Valid signature + status check before accepting | D6 (Mock signs callbacks) |
| EIR-03 | M | Record SMS delivery status | D8 (Mock) |
| EIR-04 | M | Push without sensitive data | Later (with push) |
| EIR-05 | M | Daily export to core system | D9 |
| EIR-06 | M | AI requests without personal data | Later (with AI) |
| EIR-07 | C | NIRA check | Later |

### Non-functional (NFR)
| ID | Pri | Requirement (short) | When |
|---|---|---|---|
| NFR-P-01 | M | Card opens in 2 s on 3G | D4 (small payloads, cache); measured Later |
| NFR-P-02 | M | 95% of requests under 1 s | Built for; measured Later |
| NFR-P-03 | S | 200 concurrent users | Later |
| NFR-P-04 | S | 5 photos in 60 s | D7 (compression); measured Later |
| NFR-R-01 | M | No duplicates on retry | D1 (filter), D5–D7 |
| NFR-R-02 | M | Claim draft survives restart, 7 days offline | D8 |
| NFR-R-03 | M | SMS retried twice within 1 h | D8 |
| NFR-R-04 | M | Pending payments final within 24 h | D6 |
| NFR-R-05 | M | State changes recorded with time and actor | D1 |
| NFR-AV-01 | M | 99.5% availability | Later |
| NFR-AV-02 | M | Cards and drafts offline | D4, D8 |
| NFR-AV-03 | M | Restore in 4 h | Later |
| NFR-S-01 | M | PIN lock, keystore tokens, encrypted drafts | D2 (incl. fingerprint), D8 |
| NFR-S-02 | M | TLS, pinning, signed callbacks | D6 (callbacks); TLS + pinning Later |
| NFR-S-03 | M | Role-limited records, attempt limits, validation | D2 onward |
| NFR-S-04 | M | Encryption, health key, 15-min links, insurer separation | D5 (fields, links), D1 (insurer_id); disk encryption + RLS Later |
| NFR-S-05 | M | Staff 2FA set at the insurer's provider, append-only audit, DPIA | D1 (audit), D2 (Keycloak 2FA); DPIA Later |
| NFR-S-06 | M | AI contract | Later (with AI) |
| NFR-M-01 | M | Publish content without app update | D3–D4 |
| NFR-M-02 | M | Automated tests for the four flows | D1 (CI), D10 (E2E) |
| NFR-M-03 | M | Each insurer configured separately | D1 (insurer settings) |
| NFR-C-01 | M | Card versions and confirmations retrievable | D3, D6 |
| NFR-PO-01 | M | Android 8.0+ | D1 (Expo target); device tests Later |
| NFR-PO-02 | S | iPhone from same code | Comes with Expo; not tested |
| NFR-PO-03 | M | Dashboard on current browsers | D10 quick check |
| NFR-PO-04 | M | Server on any Linux host | D1 (Docker) |
| NFR-U-01 | M | ≤ 60 words per card | D3 (validation) |
| NFR-U-02 | M | 4 of 5 users unaided | Later (user test) |
| NFR-U-03 | M | 360 px, scaling, contrast, labels | Built in from D2; audited Later |
| NFR-L-01 | S | Four languages | Later |

**Must FR count** (checked by script): 58 total. Full by D8: 47. Full by D9: 54. Partial:
FR-N-01 (no push), FR-S-10, FR-S-16. FR-M-07 added 22 Dec. FR-AI-03 counts only if the assistant is built.

## Appendix B — Design rules from the SDD that are easy to miss

| Rule | SDD | When |
|---|---|---|
| Every row carries `insurer_id`; queries filtered by it | 1.4, 5.2.5 | D1 (RLS Later) |
| Audit rows insert-only and hash-chained | 5.2.4 | D1 |
| Logs mask names, phones, ID numbers | 6.4 | D1 |
| Idempotency: `(client, key, response)` kept 24 h, same transaction | 3.5 | D1 |
| State machines refuse undeclared moves; each move writes an event + audit row | 3.2 | D5–D7 |
| Modules call each other only through service interfaces | 2.2 | D1 (Modulith test) |
| SMS code: 6 digits, 5 min, 5 tries, 3 resends an hour | 5.2.1 | D2 |
| New device needs SMS code and PIN | 5.2.1 | D2 |
| Forgotten PIN: SMS code to the registered number, then a new PIN; refresh tokens on other devices revoked (not in SRS/SDD yet; proposed for 5.2.1) | — | D2 |
| Name (first, middle, surname) asked after the SMS code, before the privacy summary (FR-A-01; Figma 07b) | — | D2 |
| Access 15 min; refresh 30 days, rotated, revoked on logout | 5.2.1 | D2 |
| One Published version per product and language; edits make a new Draft | 3.2.1 | D3 |
| Client mid-read keeps their version; "This policy was updated" | 3.2.1 | D4 |
| Editor ≠ approver; requester ≠ approver; approver within limit | 3.7.5 | D3 |
| Health answers: separate key; only with `staff_permission` | 5.2.3 | D5 |
| Files: scan status; image hash stored | 3.1.1 | D5, D7 |
| Provider status checked before activation, in one transaction | 3.3, 5.3 | D6 |
| Retry creates a new payment row | 3.2.3 | D6 |
| Late claim accepted and marked late, never auto-declined | 3.2.4 | D7 |
| Deadline warning from 3 days before | 3.5 | D7 |
| Above the officer's limit: stays Under assessment with open approval | 3.2.4 | D7 |
| Changing the payout number needs SMS code and PIN | 5.2.6 | Later (payout Later) |
| Opening a client record or full ID writes `record_view` with reason | 3.7.5 | D9 |
| Policy cancellation needs a second staff member | 2.6 | D8 |
| Outside calls retried with growing delays; failed-jobs list | 5.3 | D8 |
| Modules switch on per insurer (feature flags) | 6.3 | D1 |
| Reversible migrations | 6.3 | D1 |
| Staff domain check on the server (the sign-in hint is not a control); find staff by provider user ID, never by email | 5.2.1 | D2 |
| Health data hidden from anyone without the permission, who also cannot decide it | 5.2.2 | D5, D7 |
| Beneficiaries frozen at signing; never in SMS or push | 3.11 | D1 (trigger), D5 |
| Typed actors: a check allows only the id matching the type | 3.11 | D1 (V10) |
| If a diagram and the text disagree, the text and data model (3.1–3.5) rule | 3.12 | Always |

## Appendix C — Scheduled jobs

| Job | Does | When built |
|---|---|---|
| Payment reconciliation | Ask the provider about pending / timed-out payments for 24 h | D6 |
| SMS retry | Retry twice within 1 h, then show in app | D8 |
| Quote expiry | Quoted → Expired after validity | D8 |
| Instalment | Reminders; grace → paused → cancelled | D8 |
| Overdue claims | Flag claims past stage target; ask for a reason | D8 |
| Claim auto-close | Paid / Declined → Closed after 30 days quiet | D8 |
| Idempotency clean-up | Drop stored responses older than 24 h | D8 |
| Core-system export | Daily CSV of new and changed records | D9 |
| Complaint reply-by and data-request alerts | Flag items near or past due | D9 |
| Reading analytics | Median time and first-try failure rate per card | Later |
| Renewal | Offers 30 days before the end | Later |
| Retention | Delete or anonymise data past its period | Later |
| Monthly reports | Totals by product | Later |
