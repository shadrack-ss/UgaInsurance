# Applications, quotes and policies (`applications`)

## Why

A client asks for cover, an underwriter prices it, the client reads the one-screen summary and signs
with an SMS code, and a policy exists. The *answers* are not the contract; the **quote** is, and what
the client saw is stored with the confirmation (FR-P-06).

## States (SDD 3.2.2)

`draft → submitted → (info_requested | visit_booked | decline_awaiting_approval) → quoted → confirmed
→ signed → active`, with `declined`, `expired` and `withdrawn` as ends. `ApplicationStates` holds the
only allowed moves; any other is a 409. One open application per client and product (a unique index).

## The rules

- **Material facts:** the questions that decide the risk carry a notice saying why they are asked and
  that a false answer can cancel cover (FR-P-03). The declaration is required to submit.
- **Health answers** are encrypted with their own key and shown only to underwriters holding the
  `health_data` permission; an application with health content goes only to them (FR-S-18).
- **Information requested** pauses the waiting clock until the client replies (FR-P-12).
- **A decline is proposed by one underwriter and agreed by a second** before the client is told; the
  reason is written in plain words (FR-P-13). `DeclineApproval` is the handler in Approvals.
- **A quote** has the premium, sum insured, excess, what is insured, terms and each way to pay with its
  instalment (loaded for the product). A new quote supersedes an unsigned one; a signed one is frozen.
- **Signing:** the client picks a frequency and confirms; a 6-digit code goes by SMS, works 5 minutes,
  3 tries then a 30-minute lock, and **only for the exact summary it was sent for** (a hash of quote,
  frequency, content version and beneficiaries; change any and the code is dead) (FR-P-07).
- **Beneficiaries** (names, relationship, phone, shares totalling 100) are replaced as a list and
  frozen by a trigger once the application is signed (FR-P-14). They never appear in SMS.
- **A policy** is created at signing as `awaiting_payment`: it gives no cover until the first payment
  is confirmed, and `Policies.activate` is the one way to start it (called by payments, in the same
  transaction as the money, FR-M-02). Its number, client, product, version and frequency never change.

## Policy lifecycle after the first payment (Day 8, tested)

`Policies.enterGrace / pause / resume`, driven by payments' instalment job. Cancelling is
`PolicyCancellation`: finance or an administrator asks, a *different one of them* agrees in Approvals
(SDD 2.6), and the client is told.

## Not done

Branch visits (FR-P-09) and SIM-swap pause (FR-P-10): the state exists, the screens come later.

## Tests

`ApplicationsTests` (8), `SignAndPayTests` for signing.
