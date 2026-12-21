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
