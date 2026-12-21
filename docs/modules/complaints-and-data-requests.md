# Complaints and data requests (Day 9)

Two modules, `complaints` and `datarequests`, both reached from the client's Help tab ("Complaints and my data")
and from the compliance officer's dashboard.

## Why they are separate modules
Data requests ask every module for its part of a client's data. If they lived in `privacy`, `privacy` would depend
on `accounts` while `accounts` already depends on `privacy` (consents), and Modulith refuses cycles. So the
requests are their own module, and the modules contribute through two small contracts in `shared.privacy`.

## Complaints (FR-S-14)
- The client writes one (20 to 2,000 characters), optionally about one of their own claims.
- It gets a **reply-by date** (`REPLY_DAYS = 14`, a placeholder until the insurer states its target). The date is
  stored on the complaint, so changing the constant never moves a date a client was told.
- Open or escalated and past its date = **overdue**. Within 3 days = **due soon**. Both show in the queue and on
  the waiting board.
- A person writes the answer (open to answered); a complaint nobody can settle is **escalated** to the principal
  officer (a name, because they may have no account); an answered complaint can be closed.
- Handled by the compliance officer, claims managers and administrators.
- The client always sees how to take it further: the Insurance Regulatory Authority. The authority's own contact
  details are the insurer's to add.

## Data requests (FR-A-05, FR-S-13)
- Types: **copy**, **correction**, **deletion**. One open request per type per client. Due in 30 days
  (`DUE_DAYS`, a placeholder).
- The compliance officer must **check who is asking** first; every action refuses before that.
- **Copy.** Each `ClientDataSource` (accounts, applications, claims, payments, notifications, consents, complaints)
  adds its part, **health answers included**. The result is encrypted in `data_request.copy_enc` and reached only
  through a signed link sent by SMS to the phone on record (24 hours; `LINK_HOURS`). The compliance officer has no
  health permission and never sees the copy; no endpoint returns it to staff. They can send a fresh link.
- **Correction.** Names and language are corrected by the compliance officer. A correction the client marks as
  about **health** is hidden from the compliance officer (the text too), **routed** to an underwriter or claims
  officer who holds the health-data permission, and only that person can finish it. Changing a health answer
  itself is not built: the routed officer records the outcome and the letter.
- **Deletion.** Each `ClientDataEraser` deletes what it may and returns what it kept and why; the client's letter is
  built from those lines. Policies, claims, payments, applications that went past a draft, complaints and the
  record of consent are kept. If nothing needs keeping, the account is closed and the name, phone and ID are
  replaced (not removed, so the rows that must stay still have something to point at); the answer then goes by
  SMS, since the client can no longer open the app. The legal wording of "why kept" is placeholder text for the
  insurer's data protection officer to confirm.
- **Refusal** carries a plain reason the client reads.

## What is not built
- Changing a health answer on the application from the routed officer's screen.
- Alerts by SMS or email to staff about due dates: they show on the queue and the waiting board only.
- Tests for the keep-records deletion path (needs a signed policy); only the no-records path is tested.
