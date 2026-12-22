# Demo script (UC-01 to UC-08)

About 25 minutes. Start the services as in the [README](README.md#run-locally): the database and Keycloak with
`docker compose`, the API with the `dev` profile, the dashboard on port 5173 and the phone app in a browser on
port 8081. In development SMS is *mock*: codes are read from `GET http://localhost:8080/dev/sms/outbox`, and the
mobile money prompt has a **Test prompt** to approve or refuse. Staff sign in through Keycloak with the demo
users (passwords in `infra/keycloak/ugainsurance-realm.json`). Everything automated in this script is also run,
without a screen, by [FullJourneyTests](api/src/test/java/ug/ugainsurance/journey/FullJourneyTests.java).

The demo database already holds three invented clients with policies in different states, one claim being
assessed, a failed payment and some money that matched nothing (`R__dev_seed_demo.sql`). They have no PIN, so they
appear on the staff screens only. For the phone, register a new number as in step 2.

| Step | Who | What to do | What to point out |
|---|---|---|---|
| 1. UC-08 Publish content | `content.editor@…`, then `compliance.officer@…` | Content → open Funeral Cover → edit a card → submit. As the compliance officer open Approvals → read the change → publish. | A card has at most 60 words. A check has an explanation. Nothing reaches clients until a second person approves (FR-S-08). |
| 2. UC-01 Understand a policy | Phone, no account | Browse → Funeral Cover. Read the cards, answer a check wrongly then rightly, open the full wording, leave and come back. | Read % counts key cards only. It resumes at the last card. The wrong answer is explained. |
| 3. UC-02 Apply | Phone | Register: phone, code from the outbox, name, privacy summary, consents, 4-digit PIN. Apply: fill the proposal, upload an ID, add beneficiaries, submit. | The form comes from the insurer's own definition. The draft saves as you go. |
| 4. UC-06 Review an application | `underwriter@…` | Applications → open it. Note the Read % and Understood. Issue a quote. | The underwriter sees how much the client read before signing (FR-P-02). |
| 5. UC-03 Quote, sign, pay | Phone | Open the quote → choose monthly → tick that you have read it → Confirm and sign. Enter the code from the outbox. Pay with MTN → Test prompt → Approve. | The code is bound to this quote. Three wrong codes lock it. The SMS carries no amounts or names. Cover starts after the first payment. |
| 6. UC-04 Report a claim | Phone | Claims → Report a claim. Choose the type and day: the report-by date and checklist appear first. Add documents and submit. Try it with the network off, then on. | The draft is stored encrypted and sent once; sending twice never makes two claims. |
| 7. UC-07 Process a claim | `claims.officer@…` | Claims → take it → ask for a document (the clock stops) → approve with a loss and excess. Then as `claims.manager@…` approve a payout above UGX 2,000,000 in Approvals. | Above the officer's limit a second person must agree. A decline names the policy clause and needs a second officer. |
| 8. UC-05 Track a claim | Phone | Open the claim: stage, the written reason, a message from the officer. | The client sees the same stages the officer works through. |
| 9. Operations | `administrator@…`, `finance.officer@…` | Clients → open a record (a reason is asked for and logged). Payments → match the stray UGX 1,575 to Brian's policy (copy its ID from Policies by state, in the grace state), see the failed payment. Team → ask to change a limit, then approve as `administrator2@…`. Audit log → search, then Check the chain. Export → download policies. | Everything is logged. Changes to who may do what need a second administrator. Matching money needs the exact amount. |

## Renewal (FR-M-07)
A job at 06:40 opens a renewal in the underwriting queue 45 days before a policy ends. The underwriter takes it,
quotes (saying why anything changed), and the client sees this year beside next year, then signs and pays as usual.
A demo policy ends a year from now, so to show it, first move its `end_date` to 40 days ahead in the database and
run the job.
Waiting-period lines drop off a renewal once served. Which lines, and after how many months, is set in
`products.waiting_periods` (the funeral demo has it); there is no dashboard screen for it yet.

## Known gaps to say out loud
- Push messages are not built: stage and payment messages go by SMS and in the app (FR-N-01 partial).
- Refunds are marked, not paid. Staff invites are made in Keycloak, not in the dashboard.
- Messages, FAQ and branding screens, the AI assistant and other languages come after the deadline.
- Nothing has been measured for speed or availability, and no user test has been run (NFR-P-02, NFR-AV, NFR-U-02).
- The 14-day complaint reply, 30-day data request and approval limits are placeholders until the supervisors confirm them.
