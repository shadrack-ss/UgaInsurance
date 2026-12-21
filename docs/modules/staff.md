# Staff, approvals and the audit log (`staff`, `audit`)

## Why

Staff are a small, known group and the data they touch is other people's. They sign in through the
insurer's own identity provider (no password stored here); what they may do depends on their role and
on permissions someone else granted; and what they did is written where it cannot be changed.

## The rules

- **Sign-in (FR-S-19):** the token must come from an issuer an insurer configured, the email must be
  verified and in that insurer's domain (for Google, the `hd` claim too), and the person is found by
  the provider's user ID, **never by email**. Otherwise they see *No access yet*. Refusals are written
  to the audit log in their own transaction and shown to administrators.
- **Roles** (7) come from `staff_users`, not the token. `Roles.require` is the check every service uses.
- **Health data** (`HealthDataAccess`): only underwriters and claims officers who hold the `health_data`
  permission can see health answers, medical documents and health claims; everyone else sees them
  hidden and cannot decide them.
- **Second-person approval (`Approvals`):** one asks, a different person with the right role and a high
  enough limit agrees or refuses. Each kind is an `ApprovalHandler` supplied by the module that owns
  the record (application decline, claim decline, payout above limit, policy cancel, …). One open
  request per record and kind.
- **Audit log:** every staff and system action on client data is a row, each holding the hash of the
  previous one for that insurer, so changing or removing a row breaks the chain and `verify` finds
  where. The database also refuses UPDATE and DELETE.

## Tests

`StaffSignInTests` (13), `ApprovalsTests` (6), `AuditLogTests` (3).

## Waiting board (Day 8, FR-S-03)
The dashboard Home shows what is waiting for the signed-in role, longest first, with the time waited
(time spent waiting for the client left out): applications for underwriters, claims for claims staff
(overdue first), policies behind on payment for finance and administrators. It reuses the queue
endpoints each page already has, so there is no separate board API to drift from them.

## Day 9 operations screens

- **Clients** (`clientrecords`, FR-S-12): search needs no reason, opening a record needs one (10 to 300 characters)
  and the whole National ID a further one, within 30 minutes of the same person opening the record. Both are
  written to `record_view` and the audit chain before anything is returned.
- **Audit log** (`AuditSearch`, FR-S-06): search by action, kind of record and dates, 50 at a time, plus "check the
  chain". Read-only, compliance officer and administrators.
- **Export** (`exports`, FR-S-05, EIR-05): CSV of new and changed policies, payments and claims since a date, built
  from `CoreExportSource` beans each module supplies. Never claim text. Formula-looking cells are prefixed with an
  apostrophe. A daily copy is written to `ugainsurance.exports.dir` at 02:00 when it is set. Every download is audited.
- **Team** (`StaffAdmin`, FR-S-11): role, approval limit and the health-data permission. Each is a request a
  *second administrator* agrees (`role_change`, `limit_change`, `staff_permission_grant/withdraw`). A limit cannot
  exceed the role's ceiling in `role_permission` (no row = zero). Moving someone out of underwriter or claims
  officer ends their health permission. Staff invites go through Keycloak and are not built here.
- **Staff sign-in** (`SignInSettings`, FR-S-19): provider, domain, issuer, audience, client ID, second factor. A
  second administrator agrees (`staff_signin_change`). The new domain must be the asker's own email domain, so a
  change cannot lock them out.
- **Payments** (`FinanceDesk`, FR-S-16): received totals, failed and timed-out payments, and money that matched no
  payment. A signed callback for an unknown reference is kept in `unmatched_payment`; a person matches it to a
  policy (the amount must equal what is due, then it settles with a receipt) or marks it to be paid back. Refunds
  and the second person above a limit are not built. The callback carries no insurer, so unmatched money is kept
  only when the system has exactly one insurer.
- **Products** (`Products`, FR-S-10): payment rules (grace, pause, cancel days) and claim types with their document
  checklists are edited with the product, through the same compliance approval for a live product. Only the fields
  the app reads are kept.
- **Not built:** FR-S-15 policies-by-state list, and the Day 9 "messages, FAQ and branding" screens (Later in the plan).
