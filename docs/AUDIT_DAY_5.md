# Requirements check — Day 5, Apply and underwriting (19 Dec 2026)

Each requirement that DEVELOPMENT_PLAN.md maps to Day 5 was checked against SRS v1.6 and SDD v1.6,
as in [Days 1–3](AUDIT_DAYS_1-3.md) and [Day 4](AUDIT_DAY_4.md).

**Status:** ✅ done and tested · 🟡 partly done, the rest is on the day named · ⏳ planned for a
later day · ⚠️ needs your decision.

**Checks run:** 102 API tests (8 new in `ApplicationsTests`), dashboard lint and build, phone app
type-check and lint. Clicked through in the browser:
- **Phone:** log in → Funeral Cover form (Why we ask, health question) → two beneficiaries (the
  total shows red at 60%, then 100%) → check and send → *Application sent* (Figma 31).
- **Dashboard:** as `underwriter`, the queue marks it as having health answers and assigned to
  her → review → issue a quote with terms prefilled from the cards.
- **Phone again:** *Quote ready* with yearly and monthly options, beneficiaries, and who approved
  it (Figma 32). The SMS said only "your quote for application APP-1028 is ready".
- **Not clicked through:** the ID document was sent through the API, because a browser's file
  chooser can't be driven from here. Asking for information and the second-underwriter decline
  were covered by the API tests, not clicked in the dashboard.

## Apply (client)

| Req | What it asks | Status | Where |
|---|---|---|---|
| FR-P-01 | Proposal form built from fields the insurer defines | ✅ | `proposal_fields` → `GET /v1/products/{id}/form`; answers checked by type. The seed has forms for all three products. Editing forms on the dashboard (Figma 50) is FR-S-10, Day 9 |
| FR-P-02 | Upload ID, photos and documents; photos of what is insured carry time and GPS | 🟡 | API refuses a vehicle photo without time and place (tested). Files are recognised by their first bytes (JPEG, PNG, PDF), hashed, at most 10 MB. The phone uses the camera with location. **Not yet tried on an Android phone** |
| FR-P-03 | Each material question says why it is asked and that a false answer can void cover | ✅ | *Why we ask* and the warning under each one (Figma 09); a declaration is required to submit (tested) |
| FR-P-04 | Quote: premium, sum insured, excess, cover start, validity, approver, what is insured, benefits, limits, conditions, exclusions, instalments per frequency | ✅ | Underwriter issues it; terms prefilled from the cards the client read; instalment, number of payments and total per allowed frequency, with the product's loading (tested) |
| FR-P-08 | Save a draft and continue later | ✅ | *Save draft* on every step; one open application per client and product (tested) |
| FR-P-11 | Client sees the stage; told by SMS and push when the quote is ready | 🟡 | Stage tracker Sent → Underwriter review → Quote ready → Sign and pay; SMS plus an in-app message. Push is in-app only until FCM (planned) |
| FR-P-12 | Information requested: what, why, by when; client uploads; clock pauses | ✅ | Request info → client sees note and due date, adds files or a reply; paused time is left out of *waiting* (tested) |
| FR-P-13 | Decline needs a second underwriter; client sees reason, guideline, when to reapply, how to complain | ✅ | *Decline awaiting approval*: the client still sees *Underwriter review*. The proposer cannot agree to their own decline; after a second underwriter agrees, the reason, guideline, date and complaint route are shown (tested) |
| FR-P-14 | Beneficiaries: names, relationship, optional phone, share; total 100; on quote and summary; frozen at signing; shown on claims; never in SMS or push | 🟡 | Step 2 of the form; total 100 refused otherwise (tested); on the quote and the staff review; never in SMS (tested). Frozen at signing by the V10 trigger, but signing comes Day 6; the claims view comes Day 7 |
| FR-P-09 | Branch visit | ⏳ Later | The *Visit booked* state and its moves exist; no screen |

## Underwriting (staff)

| Req | What it asks | Status | Where |
|---|---|---|---|
| FR-S-01 | Review, request information, quote, approve or decline with a reason; every quote issued by an underwriter | ✅ | Figma 21 queue and 34 review; quote and decline only by the assigned underwriter |
| FR-S-18 | Health applications go only to permitted underwriters; others see health hidden, cannot quote or decline, can request information | ✅ | Assignment picks only permitted underwriters when there are health answers or a medical document. For others, health answers and medical documents are hidden, quoting and declining are refused (403), and asking for information still works (tested). Viewing health answers writes an audit entry. A decline of a health application can only be agreed by a permitted underwriter |
| FR-S-03 | Waiting time | 🟡 | *Waiting* column without the paused time; the full board is Day 8 |

## Design rules and non-functional

| Rule | What it asks | Status | Where |
|---|---|---|---|
| SDD 3.2.2 | 12 states; any other move refused; every move writes an event and an audit entry | ✅ | `ApplicationStates` table; `application_events` is insert-only (V13); a move out of *Declined* is refused (tested) |
| FR-P-06 (part) | A quote never changes; a change is a new quote | ✅ | V13 trigger refuses changes to an issued quote's figures (tested); a new quote supersedes the old one, which is kept |
| SDD 5.2.3 iii | National ID and health answers encrypted in the application; health with its own key | ✅ | AES-256-GCM `FieldCipher`; keys from `FIELD_KEY` / `HEALTH_KEY` (KMS later); the NIN is stored on the client and shown masked (tested) |
| SDD 5.2.3 iv | Files only through signed links that expire in 15 minutes; every upload scanned | 🟡 | Signed links (a changed signature or expiry is refused, tested). **The scan is a stub that marks files clean**, as planned, until a real scanner is chosen |
| Plan | Object storage | ✅ decided | Local disk behind `FileStore`; S3-compatible storage later without changing modules |

## Choices made, for your review

1. **Quotes are not checked against the underwriter's approval limit.** The SDD's limits are
   about payouts and refunds. Say if quotes above a premium should also go to a second person.
2. **Assignment is to the underwriter with the fewest open applications.** Health applications
   go only to permitted ones. Reassigning is the claims manager's job (Day 9).
3. **Phone numbers of beneficiaries are optional and only Ugandan mobiles**, like the client's own.
4. ⚠️ **Withdrawing while a decline waits for approval** leaves that approval request open.
   Approving it later is refused because the application has moved on. A cancel step for approval
   requests would tidy this up. It's small, and I can add it when you want.

## Still open after Day 5

- Signing and paying (Day 6) close FR-P-14's freeze at signing and use the quote.
- Try the camera, location and uploads on an Android phone.
- Choose a virus scanner before real clients upload anything.
