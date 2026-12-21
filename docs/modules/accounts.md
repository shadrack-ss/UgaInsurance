# Accounts and privacy (`accounts`, `privacy`)

## Why

A client is a phone number. There is no email and no password to forget: the number proves who they are
(an SMS code the first time on a phone), and a 4-digit PIN or the fingerprint opens the app after that
(FR-A-01, FR-A-03). The privacy notice and the consents are shown before anything is kept (FR-A-04).

## The rules

- **SMS code:** 6 digits, valid 5 minutes, 5 tries, a minute between sends, 3 resends an hour (so 4
  codes an hour per number). Only a keyed hash is stored. A code is for one purpose (`register`,
  `new_device`, `reset_pin`); a confirmed code returns a 10-minute ticket for the next step.
- **PIN:** 4 digits, so only 10,000 values. A stolen database must not be enough to try them all, so
  every PIN and code is HMAC-ed with a *pepper held outside the database*, and PINs then go through
  Argon2id. Five wrong tries lock log-in for 30 minutes.
- **Tokens:** access token 15 minutes; refresh token 30 days, *replaced on every use*. A refresh token
  used twice was copied, so every session of that client is ended.
- **New device:** needs the SMS code and the PIN. Resetting a forgotten PIN sends a code to the
  registered number, then sets a new PIN and signs the other devices out.
- **Consents** are rows, never edits: each answer is a new row with the notice version it was given
  under, so the history is kept and a change of notice asks again (re-consent).
- **National ID** is stored encrypted and shown masked.

## What it reuses

`Secrets` (hash and pepper), `SmsCodes`, the SMS sender in `notifications`, `FieldCipher` in `shared`.
Other modules see a client only through `ClientDirectory` (names, phone, language, masked ID).

## Not done

No social login and no email: the phone number is the only way in.

## Tests

`ClientAuthTests` (17): register, wrong and expired codes, locks, new device, PIN reset, refresh reuse.
