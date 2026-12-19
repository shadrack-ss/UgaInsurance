# Schema guide

The conventions, the order, and the tables and columns the build needs that the two ERDs do not
show. Source: SDD 1.6 sections 3.1, 3.1.1, 3.7.2, 3.11, 5.2.

**Status (18 Dec 2026):** V1–V10 are written in `api/src/main/resources/db/migration/` following
this guide: 42 tables (V9 adds `shedlock`, V10 `beneficiaries`, V11 `content_flags`). Differences from the ERD worth knowing:
- `products.class` is `business_class` (`class` is a Java keyword).
- `policies` starts as `awaiting_payment` when the client signs, because the first payment needs a
  policy row to point to (the ERD links payments to policies). It becomes `active` on payment.
- `reading_progress` has its own `id` plus unique (client_id, card_id), instead of a two-column key.
- `claim_findings` holds adjuster / assessor / investigator findings (FR-C-14).
- `audit_events` and `claim_events` refuse UPDATE and DELETE through a trigger.
- **V10 (SDD 1.5, section 3.11):** `claim_events` has `actor_client_id` / `actor_staff_id` and
  `messages` has `sender_client_id` / `sender_staff_id` in place of one untyped id; a check allows
  exactly the column that matches the type (none for a `system` event). `policies (confirmation_id,
  client_id)` references `confirmations (id, confirmed_by)`, so a policy can't name a different
  client. `beneficiaries` (FR-P-14): shares are 1–100 each; the API checks they total 100 when the
  list is replaced; a trigger refuses any change once the application is `signed` or `active`.
- **V11 (card editor, Figma 47 and 15):** `products.summary`; `content_versions` gets `review_note`,
  `sent_back_by/at` and `publish_at`; at most one draft / in-review / approved version per product
  and language; `cards` gets `eyebrow`, `points` (jsonb, each with a tone: covered, not_covered,
  waiting, limit, note) and `example` (the API keeps body + points + example at 60 words or fewer);
  `content_flags` holds the covered / not-covered conflicts found at submit. Triggers refuse any
  change to the cards and checks of a version that is not a draft, any edit to a published version
  except retiring it, and deleting a published or retired version.
- **Staff sign-in settings** (provider, company domain, directory ID or issuer, client ID; FR-S-19)
  live in `insurers.settings` under `staffSignIn`, since the data model gives them no columns.
  Changing them goes through `approval` as a `config_publish`.

## 1. Where the SQL goes

Write the tables as **Flyway migrations**, not by hand in a database console:

```
api/src/main/resources/db/migration/
├── V1__extensions_and_insurers.sql
├── V2__people_and_access.sql
├── V3__content_and_learn.sql
├── V4__applications_quotes_policies.sql
├── V5__payments.sql
├── V6__claims_and_files.sql
└── V7__privacy_service_control.sql
```

Why: the same schema then builds on any machine, in tests and on staging, and every change is
versioned (SDD 6.3). Rules:
- Once a file has been applied, **never edit it**; add `V8__...` for changes.
  (Before the first commit it's fine to wipe and redo: `docker compose -f infra/docker-compose.yml down -v`.)
- Apply them by running the API (`./mvnw spring-boot:run` in `api/`) — Flyway runs on start-up.
  `ddl-auto: validate` means Hibernate never creates tables; it only checks the entities match.

## 2. Conventions for every table

| Rule | How | Why |
|---|---|---|
| Primary key | `id uuid primary key default gen_random_uuid()` | ERD uses uuid; built into PostgreSQL 16 |
| Insurer | `insurer_id uuid not null references insurers(id)` on **every** table except `insurers` | SDD 5.2.5; the ERD leaves it off several tables |
| Timestamps | `created_at timestamptz not null default now()`, `updated_at timestamptz` | All times in UTC |
| Names | `first_name`, `middle_name` (nullable), `surname` — never one name column | SDD 3.1 data rule |
| Money | `bigint` in whole UGX (column names end in `_ugx`) | UGX has no cents; no float rounding |
| Statuses and types | `text not null` + `check (status in ('draft', ...))` | Simple; becomes a Java enum after generation |
| Flexible data | `jsonb` (proposal answers, check options, quote terms) | |
| Location | `geography(Point, 4326)` | PostGIS; GPS on photos and incidents |
| Sensitive fields | `bytea` (encrypted by the API, never plain) | National ID, health answers (SDD 5.2.3) |
| Foreign keys | Always declared, with an index on the FK column | IntelliJ uses them to create the relations |
| Names in SQL | `snake_case`, tables plural as in the ERD | |

## 3. Order (each file only references tables from earlier files)

1. **V1** `create extension if not exists postgis;` · `insurers`
2. **V2** `role_permission` · `staff_users` · `staff_permission` · `clients` · `client_devices` · `refresh_tokens` · `otp_codes`
3. **V3** `products` · `content_versions` · `cards` · `checks` · `reading_progress` · `card_view_events`
4. **V4** `proposal_fields` · `applications` · `application_documents` · `quotes` · `confirmations` · `signing_record` · `policies` · `payment_schedule`
5. **V5** `payments` · `idempotency_keys`
6. **V6** `files` · `claims` · `claim_events` · `claim_documents` · `messages`
7. **V7** `consent` · `question` · `complaint` · `data_request` · `record_view` · `approval` · `config_version` · `notifications` · `audit_events`
8. **V8** indexes on foreign keys · **V9** `shedlock` · **V10** typed actors, policy-client key, `beneficiaries` · **V11** card editor fields, `content_flags`, frozen-content triggers · **V12** single-use tickets and sender address on `otp_codes`, plain-language reviewer on `content_versions`, `config_version.published_at` and one open change per setting · **V13** `application_events` (insert-only), application numbers (APP-1001), `has_health`, decline proposer and approval, info reply, one open application per client and product, `products.beneficiaries` (none / offered / required), `national_id` field type, `application_documents.is_health`, quotes final once issued · **V14** `glossary_terms` (term, aliases, plain definition ≤ 40 words, other name, card type for "More on card N") and `glossary_examples` (what a term means on one product) · **V15** policy and receipt numbers (POL-2026-1001, RCT-100001), `signing_record.summary_hash` (the code works only for the summary it was sent for), one open payment per policy, `payments.callback_at`, policy terms final once signed, signing evidence never deleted

Note `files` must exist before `application_documents`; put `files` in V4 (or move
`application_documents` to V6). Your choice — just keep the "earlier files only" rule.

## 4. Tables the ERDs don't show but the build needs

| Table | Why it is needed | Key columns |
|---|---|---|
| `insurers` | Every `insurer_id` points here; SRS 2.2.2 site adaptation | name, code, logo_url, colours (jsonb), sms_sender_name, enabled_modules (jsonb: learn, apply, claim…), settings (jsonb: retention periods, target times) |
| `otp_codes` | SMS codes for sign-up and new devices (FR-A-01) | phone, purpose (register / new_device), code_hash, expires_at, attempts, consumed_at |
| `client_devices` | New device needs SMS code + PIN (SDD 5.2.1) | client_id, device_id, first_seen_at, last_seen_at, trusted |
| `refresh_tokens` | 30-day rotating refresh, revoked on logout | client_id, device_id, token_hash, expires_at, replaced_by, revoked_at |
| `card_view_events` | Anonymous time-per-card (FR-L-09) — must **not** link to clients | device_random_id, card_id, seconds, check_answer_correct, viewed_at |
| `proposal_fields` | Insurer-defined proposal form (FR-P-01, FR-P-03) | product_id, position, key, label, field_type, required, options (jsonb), is_material_fact, why_asked, is_health |
| `application_documents` | Uploads on applications (FR-P-02); ERD only has `claim_documents` | application_id, file_id, kind, gps, taken_at, hash |
| `idempotency_keys` | Retries never duplicate (NFR-R-01, SDD 3.5) | owner_id, key, request_hash, response_status, response_body (jsonb), created_at; unique (owner_id, key) |

Product rules that FR-S-10 needs on `products` (or a `product_rules` table): `payment_frequencies`
(jsonb with price per frequency), `grace_days`, `pause_days`, `cancel_after_days`,
`waiting_periods` (jsonb), `claim_types` (jsonb: type, checklist, target hours per stage).

## 5. Columns to add to ERD tables

| Table | Add | Why |
|---|---|---|
| `products` | `insurer_id` FK (it's in the ERD but `insurers` isn't), unique (insurer_id, code) | |
| `content_versions` | unique (product_id, language, version_no); `submitted_by`, `approved_by`, `retired_at` | Editor ≠ approver (FR-S-04) |
| `cards` | `clause_ref`, `is_key_fact`, check `type in (...)` with the 8 card types from SDD 3.2.1 | FR-L-06, FR-L-04 |
| `checks` | `options jsonb` (2–3 options), `correct_index` | |
| `clients` | unique (insurer_id, phone); `national_id_enc bytea` (only when the product needs it) | |
| `staff_users` | unique `idp_subject`; `removed_at` | Removed staff are refused |
| `applications` | `info_requested_at`, `info_due_at`, `clock_paused_ms` (or similar), `health_answers_enc bytea` | FR-P-12 paused clock; health data encrypted separately |
| `quotes` | `status` (issued / signed / expired / superseded), `signed_at`; frequencies with instalment and total (jsonb) | Signed quote frozen (FR-P-06) |
| `confirmations` | `quote_id` unique | One confirmation per quote |
| `policies` | `client_id`, `product_id`, `content_version_id`, `grace_until`, `paused_at`, `cancelled_at` | Easier queries; lifecycle job |
| `payments` | `payment_schedule_id`, `provider_reference` unique, `idempotency_key`, `failure_reason`, `timed_out_at` | FR-M-08, SDD 3.2.3 |
| `claims` | `client_draft_id` unique per client, `stage_entered_at`, `docs_due_at`, `overdue_reason` | Idempotent sync; overdue job; paused clock |
| `claim_events` | No `updated_at` — append-only | |
| `notifications` | `body`, `attempts`, `last_attempt_at`, `show_in_app` | Retry twice, then in-app (FR-N-04) |
| `approval` | `status` (pending / approved / rejected), check (`approved_by <> requested_by`) | Second-person rule in the database too |
| `audit_events` | `role`, `device`, `insurer_id`, `prev_hash`, `hash` | Hash chain (SDD 5.2.4) |

## 6. After writing the tables: generating entities in IntelliJ

1. Start the database: `docker compose -f infra/docker-compose.yml up -d`.
2. Run the API once so Flyway creates the tables.
3. IntelliJ → Database tool window → **+ → Data Source → PostgreSQL**:
   host `localhost`, port `5434`, database `ugainsurance`, user `ugainsurance`, password `ugainsurance_dev`.
4. Right-click the tables → **JPA Entities from DB** (in IntelliJ IDEA Ultimate; the Community
   edition doesn't have it). Put each entity in its module's `domain` package, e.g.
   `ug.ugainsurance.claims.domain`.

Fix after generating (the generator can't know these):
- `text` status columns → `@Enumerated(EnumType.STRING)` with a Java enum.
- `jsonb` → `@JdbcTypeCode(SqlTypes.JSON)` on a `Map`, `List` or record field.
- `geography` → needs the `hibernate-spatial` dependency and a JTS `Point` field.
- `bytea` encrypted columns → an `AttributeConverter` that encrypts and decrypts (we write it on Day 5).
- Relations: keep `@ManyToOne(fetch = LAZY)`; drop generated `@OneToMany` collections you don't need.
- Relations across modules (e.g. `claims.policy_id`): keep a plain `UUID policyId` field instead of an
  entity reference, so modules stay separate.
- Remove setters on append-only tables (`claim_events`, `audit_events`).

## 7. Entities as they are now (18 Dec 2026)

Generated with IntelliJ, then reshaped by one script so all of them follow the same rules (`Beneficiary` and `ContentFlag` were added by hand):

| Rule | Example |
|---|---|
| One package per module: `ug.ugainsurance.<module>.domain` | `claims.domain.Claim`, `content.domain.Card` |
| `@ManyToOne` only to an entity in the **same** module | `Card.version` → `ContentVersion` |
| Links to other modules, and to the insurer, are plain UUIDs | `Claim.policyId`, `Claim.insurerId`, `Claim.assignedToId` |
| `created_at` → `@CreationTimestamp`; `updated_at` → `@UpdateTimestamp` | |
| Other database defaults are Java field initialisers | `status = "draft"`, `graceDays = 30`, `late = false` |
| `geography` → JTS `Point` (x = longitude, y = latitude) | `ApplicationDocument.gps` |
| `jsonb` arrays → `List`, objects → `Map` | `Product.paymentFrequencies` is a `List<Map<…>>` |
| `files` table → `StoredFile` (avoids clashing with `java.io.File`) | |
| `audit_events`, `claim_events` are `@Immutable`; `audit_events.seq` is read-only | |

Module map: configuration (Insurer, ConfigVersion) · accounts (Client, ClientDevice, RefreshToken,
OtpCode) · staff (StaffUser, RolePermission, StaffPermission, Approval) · content (Product,
ContentVersion, Card, Check, ContentFlag) · learn (ReadingProgress, CardViewEvent) · applications (Application,
ApplicationDocument, Beneficiary, ProposalField, Quote, Confirmation, SigningRecord, Policy) · payments (Payment,
PaymentSchedule) · claims (Claim, ClaimEvent, ClaimDocument, ClaimFinding, Message) · files
(StoredFile) · audit (AuditEvent, RecordView) · privacy (Consent, DataRequest) · questions (Question)
· complaints (Complaint) · notifications (Notification) · shared (IdempotencyKey).

Still to do, module by module as each is built: status and type fields become Java enums;
encrypted `byte[]` fields get their converter (Day 5).

`EntityMappingTests` saves and reloads jsonb, GPS and audit rows against the local database;
`DataRulesTests` covers the V10 rules (beneficiaries frozen after signing, typed-actor checks).
