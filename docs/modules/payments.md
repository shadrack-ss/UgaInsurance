# Payments (`payments`)

## Why

Money moves between the client's mobile money account and the insurer's merchant account. UgaInsurance
holds none of it: it asks for a payment, hears the answer, and records it (SDD 3.2.3).

## States

`initiated → pending → successful | failed | timed_out`. A **retry is a new payment row**, never an
edit, so the history of what was tried stays true. At most one payment per policy waits on the provider
(a partial unique index), so a double tap cannot charge twice.

## The rules

- **Cover starts only after the provider confirms** (FR-M-02). The status change, the policy activation,
  the instalment schedule and the receipt number happen in **one transaction**.
- **Callbacks are signed** (HMAC-SHA256 with a shared secret) and must be recent; a forged or replayed
  one is refused, and one applied twice changes nothing (EIR-02).
- **A prompt nobody answers** becomes *timed out* after 10 minutes, and the reconciliation job keeps
  asking the provider for 24 hours: a late approval still starts cover (NFR-R-04).
- **The SMS receipt** names the receipt number only, never the amount.
- **Mobile money is mocked** (`MockMobileMoney`, `DevMobileMoneyController`); the real provider
  replaces `MobileMoney` without touching the rest.

## Instalments (Day 8, tested)

`Instalments` runs daily: a reminder 3 days before one is due (FR-M-05); a missed one is marked `late`
and the policy enters its **grace period** (the product's grace days); when grace ends unpaid the
policy is **paused**; paying what is overdue puts it back to active (FR-M-06). It cancels nothing
by itself.

## Tests

`SignAndPayTests` (8): confirm/sign/pay, signed-code binding, lock, expiry, failed and retried payment,
timeout then late success, callbacks, other clients' policies.
