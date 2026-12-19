# Requirements check — Day 6, Sign and pay (20 Dec 2026)

Each requirement that DEVELOPMENT_PLAN.md maps to Day 6 was checked against SRS v1.6 and SDD v1.6,
as in [Day 5](AUDIT_DAY_5.md).

**Status:** ✅ done and tested · 🟡 partly done, the rest is on the day named · ⏳ planned for a
later day · ⚠️ needs your decision.

**Checks run:** 111 API tests (8 new in `SignAndPayTests`, plus the module-boundary and entity
checks), phone app type-check and lint. Clicked through on the phone (browser, mobile size), as
the test client with the Funeral Cover quote from Day 5:
- **Summary** (Figma 04f): covered, not covered, limits, beneficiaries, premium; switched from
  yearly to monthly (UGX 5,250 a month, 12 payments, UGX 63,000 a year); ticked and confirmed.
- **Sign** (Figma 33, 33b): code sent to the registered number; a wrong code gave "2 tries left,
  then signing pauses for 30 minutes"; the right code signed and created POL-2026-1013.
- **Pay** (Figma 11, 12b, 12c): MTN with the client's own number; the test prompt was declined →
  *Payment didn’t go through* with the reason; **Try again** → approved → *Your cover is active*
  (Figma 13).
- **Policy** (Figma 41, 40): Active, 12 instalments with the first paid, the breakdown, both
  payments (one *Not paid* with its reason). **Receipt** (Figma 39): RCT number, provider reference.
- The SMS receipt read "payment received, receipt RCT-100009. Your cover is now active." with no
  amount or names.
- **Not clicked through:** the 30-minute lock, a timed-out payment and a late approval, and
  forged or replayed callbacks. The API tests cover them.

## Sign (UC-03)

| Req | What it asks | Status | Where |
|---|---|---|---|
| FR-P-05 | One-screen summary the client confirms | ✅ | `GET /v1/applications/{id}/summary`; Figma 04f; the tick is required (`accept_required`, tested) |
| FR-P-06 | Confirmation stores the content version; the signed quote is frozen | ✅ | `confirmations.version_id` = the version the client read (tested). Quote figures could never change (V13 trigger); at signing the quote is *signed* and the V10 trigger freezes beneficiaries (tested: changing them is refused). V15 also freezes the policy's number, client, product, version and frequency |
| FR-P-07 | SMS signing: 5 minutes, bound to the version, 3 tries, 30-minute lock | ✅ | Code hashed with a key outside the database; bound to a hash of the quote, frequency, content version and beneficiaries, so changing how often to pay makes the code useless (tested). 5 minutes (tested), 3 wrong codes lock for 30 minutes, and no new code while locked (tested). A minute between codes, 5 an hour |
| FR-P-10 | SIM-swap pause | ⏳ Later (Should) | `signing_record.sim_check` is stored as *not available*; needs the operators' SIM-swap API |

## Pay

| Req | What it asks | Status | Where |
|---|---|---|---|
| FR-M-01 / EIR-01 | Pay by MTN or Airtel prompt | ✅ (mock) | `MobileMoney` interface; `MockMobileMoney` waits like a real prompt. A number on the other network is refused (tested). One waiting payment per policy (index and check, tested). The phone sends an `Idempotency-Key` with each tap |
| EIR-02 | Valid signature and status check before accepting | ✅ | Callbacks need an HMAC-SHA256 of `timestamp.body` no older than 5 minutes; forged and old ones get 401; a repeated callback is ignored (all tested). The status check runs when the phone asks and in the job |
| Payment states | Initiated, Pending, Successful, Failed (provider said no), Timed out (no answer in 10 minutes) | ✅ | Only the allowed moves; a timed-out payment can still succeed (tested); a retry is a new payment (tested) |
| FR-M-02 | Cover starts only after a confirmed payment | ✅ | Signing creates the policy *awaiting payment*; a successful payment activates it, moves the application to *Active* and sets out the instalments in the same transaction (tested). If the money arrives after the planned start, cover runs a year from the day paid |
| FR-M-03 | Receipt in the app and by SMS | ✅ | `GET /v1/payments/{id}/receipt`, Figma 39; the SMS has only the receipt number (FR-N-04, tested) |
| FR-M-04 | Payment history and breakdown | ✅ | `GET /v1/policies/{id}`: yearly premium, extra for instalments, instalment, total, paid, still to pay; every instalment and payment tried (tested) |
| NFR-R-04 | Pending payments final within 24 hours | ✅ | Reconciliation job every minute: times out after 10 minutes, keeps checking for 24 hours (tested) |
| NFR-R-01 | No duplicates on retry | ✅ | Idempotency-Key on starting a payment; one open payment per policy; a callback applied once (tested) |

## Things to know

- **Mock only.** MTN MoMo and Airtel Money sandboxes come after the deadline, behind the same
  interface. The mock keeps its prompts in memory, so a restart forgets an unanswered prompt; the
  payment then times out, as if the payer never answered.
- **Paying twice.** If a timed-out payment succeeds after the client has paid again, the late
  money is counted against the next instalment, not lost. Refunds are FR-S-16 (after the deadline).
- **Paying early.** An active monthly policy can pay the next instalment at any time. Reminders,
  grace and lapse are Day 8.
- **Signing copy by SMS** (Figma 33 says "You get it by SMS") is not sent: the SMS rules allow no
  policy details. The signing record keeps the hash of the exact summary signed, and the policy
  screen shows when it was signed. Showing the signed summary itself on the policy is a small follow-up.
- **New secret:** `MOMO_CALLBACK_SECRET`, required outside the dev profile.
- **Dashboard:** no new staff screens today. The finance view (payments, failed payments, manual
  matching) is Day 9.
- **Test client:** for the browser check, the Day 5 test client's PIN was reset through the dev
  SMS outbox.
