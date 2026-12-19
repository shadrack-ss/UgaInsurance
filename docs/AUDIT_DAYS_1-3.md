# Requirements audit — Days 1 to 3 (18 Dec 2026)

Every requirement and design rule that DEVELOPMENT_PLAN.md maps to Days 1–3 was checked against
the code, using the exact wording in SRS v1.6 and SDD v1.6. Gaps found were fixed in the same
change (migration V12 and the files named below), with tests.

**Status:** ✅ done and tested · 🔧 fixed in this audit · 🟡 partly done, the rest is on the day
named · ⏳ planned for a later day · ⚠️ needs your decision.

**Checks run:** 82 API tests (`./api/mvnw -f pom.xml verify`), dashboard lint and build, phone app
type-check and lint. CI now runs all three. Clicked through in the browser: sign-up, PIN log-in,
wrong PIN, forgot PIN, the PIN screen on opening the app, staff sign-in and "No access yet",
content draft → review → flags → publish.

## Accounts and consent

| ID | Requirement (SRS v1.6) | Status | Where it is, how it is checked |
|---|---|---|---|
| FR-A-01 | Register with a phone confirmed by SMS code; first, middle (if any) and surname | ✅ | `SmsCodes`, `ClientAuth.register`; Figma 07 → 07b; `ClientAuthTests.signUpThenReadMyProfile` |
| FR-A-02 | Browse and read cards without an account | ⏳ D4 | Security config already lets public product reads be opened on Day 4 |
| FR-A-03 | Log in with phone and PIN; fingerprint optional | ✅ | `ClientAuth.logIn`; Figma 37; fingerprint keeps the PIN behind the device's biometric lock. **Not yet run on an Android phone.** |
| FR-A-04 | Privacy summary, then consents: needed uses, separate health consent, analytics and marketing off by default; tick to agree; each stored with time and notice version | ✅ ⚠️ | `Consents.record`; Figma 30, 08; four rows per answer with the notice version (test checks it). ⚠️ Health starts **off**; Figma 08a shows it on. The SRS sets no default; off is the safer reading of "separate consent". Health consent per application comes with Day 5. |
| FR-A-06 | Choose one of four languages; English where not translated | 🟡 | Language chosen and stored (🔧 now validated: an unknown code is refused, not a server error). Translated content is Later (Should). |
| FR-A-07 | Staff sign in through the insurer's OIDC provider; no staff passwords; role-limited; split names | ✅ | `SecurityConfig`, `StaffSignInService`; staff_users has no password column; roles from staff_users |
| FR-A-08 | 4-digit PIN after the code; warn not to reuse the mobile money PIN | ✅ | `ClientAuth.checkPin` (also refuses 1234, 0000…); warning on Figma 38 and 37c |
| FR-A-09 | Changed notice: show what changed in plain words; agree again before continuing | ✅ | `Consents.status`, phone home screen; `ClientAuthTests.aChangedNoticeAsksForConsentAgain` |
| FR-A-10 | Profile: language, PIN, fingerprint, reminders, offers, sign out | 🟡 | Sign out done; the profile screen (Figma 74) is Later (Should) |

## Learn content (authoring side)

| ID | Requirement | Status | Where, how checked |
|---|---|---|---|
| FR-L-02 | Key-fact cards cover covered, not covered, most it pays, waiting periods, excess, claiming; optional detail cards | ✅ | Publishing checklist blocks submit without them; `anIncompleteDraftCannotBeSubmitted` |
| FR-L-05 | One check per critical key-fact card, at least 3 | ✅ | Checklist; the client side (mark the right answer, explain) is D4 |
| FR-L-06 | Each card names its clauses; full wording before signing and in My policies | 🔧 | Clauses were checked; 🔧 the full policy wording is now required before submitting. Showing it to the client is D6. |
| FR-L-07 | Rights cards: complain to the insurer, the IRA and the Tribunal | 🔧 | Checked IRA and Tribunal only; 🔧 now also the insurer. `aRightsCardMustNameTheInsurerTheIraAndTheTribunal` |
| FR-L-08 | Tap a term for its glossary entry (Should) | ⏳ Later | SDD 3.2.1 ii "linked glossary terms" not built; plan has it Later |
| FR-L-13 | Finish screen with three points | 🔧 | 🔧 Three points are now required before submitting; the screen itself is D4 |

## Staff dashboard

| ID | Requirement | Status | Where, how checked |
|---|---|---|---|
| FR-S-04 | Editors write cards and checks; compliance approves before publishing; every version kept | ✅ | `ContentAuthoring`; editor ≠ approver in code and in a database check; published and retired versions cannot be deleted (trigger) |
| FR-S-06 | Audit log of every staff action on client data | 🟡 | Hash-chained, append-only audit log written by every staff action so far; search screen D9 |
| FR-S-08 | Flag terms on both a covered and a not-covered card; compliance resolves each before publishing | ✅ | `ConflictFinder`; review screen (Figma 15) shows only the lines containing the term. Single-word matching gives some false alarms by design. |
| FR-S-10 | Products and rules managed from the dashboard; client-facing changes approved by compliance, versioned, applied from a publish date; existing policies keep their version | 🔧 🟡 | 🔧 **Was missing**: a live product changed at once. Now a change to a product with published content becomes a `config_version`, goes to a compliance officer with a reason and a before → after summary, and applies on approval or on its date (`ProductChanges`, publishing job). `aLiveProductChangesOnlyWithComplianceApproval`. Proposal questions, claim types, messages, FAQ, branding are D5, D7, D9. |
| FR-S-11 | Invites (72 h), roles and limits, health permission, remove access; second administrator | ⏳ D9 | Approval service is ready for it; staff are linked from the dev seed for now |
| FR-S-18 | Health data definition; only permitted underwriters and claims officers | 🟡 | `HealthDataAccess` rule and seed (two with, two without); applying it to queues is D5 and D7 |
| FR-S-19 | Sign-in only for a verified email in the insurer's domain (Google: hd claim on the server) and a linked, invited person; others see "No access yet" | ✅ | `StaffSignInService`; Figma 44, 45; checked with a real Keycloak token in the browser and in `StaffSignInTests`. "Invited" comes with D9 invites. |

## Non-functional

| ID | Requirement | Status | Where, how checked |
|---|---|---|---|
| NFR-R-01 | A repeated request creates at most one record | 🔧 | 🔧 The Idempotency-Key and the stored answer now commit **in the same transaction** as the record (SDD 3.5). Before, a crash between them left the key "in progress" for 24 hours. A server error keeps neither; a refusal keeps only its answer. `theRecordAndItsKeyCommitTogether` |
| NFR-R-05 | Every state change of application, payment, claim recorded with time and actor | ⏳ D5–D7 | Audit log ready; content state changes are already recorded |
| NFR-S-01 | App opens only with PIN or fingerprint, locks after 5 minutes idle, tokens in the keystore, drafts encrypted | 🔧 🟡 | 🔧 **Was missing**: a saved session opened straight to the home screen. Now every start goes to the PIN screen and the app locks after 5 minutes without a touch or away (`session.ts`, `_layout.tsx`); checked in the browser. Tokens in SecureStore on the phone (localStorage only in the web demo build). Encrypted drafts D8. |
| NFR-S-03 | Staff see only records for their role; login and code attempts limited to 5; every input validated | 🔧 | 5 tries for PIN and code ✅. 🔧 Length limits added on every text field (names, product, cards, points, checks, notes, reasons). 🔧 "Decided" approvals now show only your own unless you are an administrator or the claims manager. |
| NFR-S-04 | Encryption at rest, separate health key, 15-minute links, insurer data separate | 🟡 | insurer_id on every row and every query filtered by it; a token from one insurer is refused at another (test). Encryption, keys and links are D5; PostgreSQL row-level security is Later. |
| NFR-S-05 | Staff provider requires a second factor; append-only audit; quarterly access review; DPIA | 🔧 ⚠️ | Append-only audit ✅ (trigger + test). 🔧 The API now refuses a staff token without a second factor (`amr` claim) unless the insurer turns that off, e.g. for Google Workspace, which enforces 2-step verification itself. ⚠️ The **dev** Keycloak realm turns it off so demo logins need no authenticator app. Access review and DPIA are process, not code. |
| NFR-M-01 | Staff publish products, cards and checks with no app update | ✅ | Dashboard content workflow; the app reads published content from Day 4 |
| NFR-M-02 | Automated tests for Learn, Apply, Pay, Claim on every release | 🟡 | API tests on every push; 🔧 CI now also lints and builds the dashboard and type-checks and lints the phone app. Flow tests D10. |
| NFR-M-03 | Each insurer configured separately | ✅ | Insurer settings (modules, sign-in, notice version) per insurer |
| NFR-C-01 | Every published version and confirmation retrievable | ✅ | Versions are frozen by triggers and never deleted; any version opens read-only |
| NFR-U-01 | At most 60 words per card, reviewed by a plain-language editor before publication | 🔧 | 60 words ✅. 🔧 **Was missing**: the reviewer now ticks "plain-language review done" on the review screen; publishing needs it, and the database refuses the writer as reviewer. |
| NFR-U-03 | 360 px, text scaling, WCAG 2.1 AA contrast, screen-reader labels | ✅ | Screens built at 360 px with labels; system text scaling left on. Contrast checked for every colour pair: all ≥ 4.5:1 except the disabled button, which WCAG exempts. |
| NFR-PO-01 | Android 8.0+ | 🟡 | Expo SDK 58 supports it; **not yet run on a phone** |
| NFR-PO-04 | Any Linux host | ✅ | Docker images; CI on Ubuntu |

## Design rules (SDD) for Days 1–3

| Rule | Status | Note |
|---|---|---|
| insurer_id on every row; queries filtered | ✅ | RLS Later |
| Audit rows insert-only and hash-chained | ✅ | trigger + `AuditLogTests` |
| Logs mask names, phones, ID numbers | 🟡 | Phones and NIN masked in every log line; names are never logged by the code, but there is no automatic name masking |
| Idempotency kept 24 h, same transaction | 🔧 | see NFR-R-01 |
| Modules call each other through service interfaces | ✅ | `ModuleStructureTests` (Spring Modulith) |
| SMS code: 6 digits, 5 min, 5 tries, 3 resends an hour | ✅ 🔧 | 🔧 a confirmed code's ticket is now **single-use** (`aTicketWorksOnlyOnce`); 🔧 at most 10 codes an hour from one address across all numbers, against SMS pumping (`oneAddressCannotAskForCodesForManyNumbers`) |
| New device needs SMS code and PIN | ✅ | `aNewPhoneNeedsTheSmsCodeAndThePin` |
| Access 15 min; refresh 30 days, rotated, revoked on logout | ✅ 🔧 | 🔧 a PIN log-in now also ends the previous session on that phone |
| Staff sessions: 12 h or 15 min idle, drafts saved first | 🔧 | 🔧 **Was missing**: the dashboard now signs out after 15 minutes idle, saves an unsaved card draft first and shows Figma 100; the 12-hour limit is the provider's session and the dashboard signs out when renewal fails |
| Refused staff sign-ins: administrators are told | 🔧 | 🔧 **Was missing**: each refusal goes to the audit log (masked email) and administrators see the last 7 days on their home page |
| Find staff by provider user ID, never by email | ✅ | `findByInsurerIdAndIdpSubject` |
| One published version per product and language; edits make a new draft | ✅ | unique index + `onlyOneVersionIsWorkedOnAtATime` |
| Editor ≠ approver; requester ≠ approver; approver within limit | ✅ | `ApprovalsTests`, `ContentWorkflowTests` |
| Modules switch on per insurer | ✅ | `aSwitchedOffModuleIsRefused` |
| No personal data in addresses | 🔧 | 🔧 the phone app passed the phone number and the reset ticket in the page address; now kept in memory |

## Still open after this audit

1. **Run on an Android phone** (NFR-PO-01, fingerprint). Needs a development build; best done once Day 4 gives the phone app real screens.
2. **A real EgoSMS message** has not been sent; it needs your credentials in `api/.env` and your number in the allow-list.
3. ⚠️ **Health consent default** (FR-A-04): kept off unless you want Figma's "on".
4. ⚠️ **Second factor in the dev realm** (NFR-S-05): off so demos work; say if you want it on (each demo user would set up an authenticator app).
5. **Row-level security, encryption keys, invites, glossary**: on their planned days (Later, D5, D9, Later).
6. **IP-based limit behind a proxy**: the API counts the connecting address. When it runs behind a load balancer, the trusted proxy setting must be configured so the client's address is used.
