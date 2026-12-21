# Claims (`claims`)

## Why

When something goes wrong the client is under stress and the clock is running. The app tells them
the deadline and what to bring *before* asking anything, and the insurer sees one clear queue.

## States (SDD 3.2.4)

`reported → (documents_requested ⇄) under_assessment → approved → paid → closed`, with
`decline_awaiting_approval → declined → closed`. A ninth state, Draft, lives only on the phone until
the claim is sent. `ClaimStates` holds the only allowed moves; each move writes a `claim_events` row
and an audit entry and sets the target for the new stage.

## The rules

- **The deadline counts from the incident date**, not the report date, in Ugandan time (FR-C-02).
  **A late claim is accepted and marked late; nothing declines it for lateness.** An incident outside
  the cover dates is flagged for the officer, not refused.
- **Reporting is idempotent:** the phone makes a draft ID once, and a retry returns the claim already
  made (a unique key on client and draft ID, plus the `Idempotency-Key`).
- **A damage photo must be taken in the app** so it carries time and GPS; a medical report marks the
  claim as health data.
- **Documents requested stop the clock.** The target is kept and pushed back by the time the client
  took; the waiting time shown leaves it out (FR-C-10).
- **Approve with an amount and excess:** payout = assessed loss − excess, never above the sum insured.
  Within the officer's limit it is approved at once; **above it the claim stays under assessment** and a
  claims manager must agree in Approvals (`ClaimPayoutApproval`, FR-C-11).
- **A decline cites the policy clause**, is written in plain words, and **the client is told only after
  a second officer agrees** (`ClaimDeclineApproval`). If not agreed it goes back to assessment.
- **Health claims** (a type marked `health`, or any medical report) are hidden from an officer without
  the permission: they see a header only, cannot take, message or decide it, and cannot agree to its
  decline (FR-S-18). Opening one writes `claim_health_viewed` to the audit log.
- **Adjusters and assessors have no accounts**; the officer records what they found (FR-C-14).
- **Messages** are typed by sender; the SMS says only that there is one.

## Not done

Mobile money payout (an officer marks an approved claim paid with a reference), testimonial, risk
signals. Day 8 adds the review request, the overdue flag and auto-close.

## Tests

`ClaimsTests` (11): guide and deadline, late claim, idempotent report, approval above the limit,
decline by a second officer, not agreed, documents and the clock, health hiding, messages, isolation.

## Follow-up (Day 8)
- **Overdue** (`ClaimFollowUp.flagOverdue`, hourly): an open claim past its stage target is flagged once
  (`overdue_flagged_at`). The target clock is stopped while documents are asked for, so those claims are
  never flagged. The officer is asked for a written reason the client reads (FR-C-05).
- **Review** (`POST /v1/claims/{id}/review`, FR-C-12): a declined claim can be sent back within 30 days,
  once, with the client's words as the reason. It reopens as *Under assessment*, unassigned, and the officer
  who proposed the decline cannot take it (`different_officer_required`).
- **Auto-close** (`ClaimFollowUp.closeOld`, daily 07:00 Kampala): a declined claim with no review request,
  and a paid claim, close 30 days on, the same 30 days as the review window. The client gets one short notice.
- **Offline draft** (phone, `claimDraft.ts`): the claim is saved as it is typed, sealed with
  XChaCha20-Poly1305 under a random key in secure storage, never deleted by the clock, and sent by itself
  when the Claims tab next has a connection. The draft ID is the Idempotency-Key, so a retry is one claim.
- Tests: four in `ClaimsTests` (overdue flag, paused clock, review, auto-close).
