# Learn (`learn`)

## Why

Insurance is sold on understanding. A client reads the cards one at a time, answers a one-tap check on
the important ones, and finishes with three points to remember (UC-01). It must work with no account
and no network (NFR-AV-02).

## The rules

- **Read** = key-fact cards viewed ÷ key-fact cards in the version (optional cards do not count).
  **Understood** = checks answered right, x of y; a right answer on a redo counts (the first answer is also kept, for analytics). **Resume** = the last card viewed.
- Reading without an account keeps the same record on the phone and sends it after sign-up or log-in.
- **Analytics** are anonymous: time on each card and check answers against a random device ID, never
  the client, kept 12 months, seen by the content team as totals only. A signed-in client's phone sends
  them only if reading analytics is on (FR-A-04); the server drops them otherwise. A nightly job
  deletes the old ones.
- The cards, checks and answers travel together so a check can be answered offline; the full policy
  wording is fetched on its own to keep a card quick to open (NFR-P-01).

## Glossary

An insurance term in a card opens a plain explanation, with an example for that product ("Your excess
is UGX 50,000 …"). The phone marks the words; the API decides which entries a version needs.

## Tests

`LearnTests` (13).
