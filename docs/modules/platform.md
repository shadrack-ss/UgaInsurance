# Platform: shared, files, notifications

## Shared (`shared`, open to every module)

- **Error format:** every error is `{code, message, field}` plus RFC 9457 fields; the phone acts on
  `code`.
- **Idempotency:** a POST with an `Idempotency-Key` stores its response for 24 hours, in the same
  transaction as the change, so a retry returns the same answer and changes nothing. A reused key with
  a different body is refused. A daily job drops old keys.
- **Tenancy:** `InsurerContext` holds the insurer for the request; `InsurerResolutionFilter` sets it
  from the `X-Insurer` header (the token later).
- **Jobs:** `SchedulingConfig` gives every `@Scheduled` method a database lock (ShedLock), so several
  API containers run each job once. `ugainsurance.jobs.enabled=false` turns them off (tests do).
- **Field encryption** (`FieldCipher`) for National IDs and health answers, each with its own key.
- **Log masking** hides names, phones and ID numbers from the logs.

## Files (`files`)

Only JPEG, PNG and PDF, recognised by their first bytes, not the name the phone sends; at most 10 MB;
a SHA-256 hash and a scan status stored. A file is **never public**: it is downloaded through a signed
link that lasts 15 minutes, and the module that asks for the link decides who may see the file.
`FileStore` is the seam: local disk now (MinIO no longer publishes community images), the insurer's
S3-compatible storage later. `StubVirusScanner` marks everything clean and must be replaced before real
clients upload anything.

## Notifications (`notifications`)

- `Notices.tell` writes the in-app message and the SMS together; the SMS leaves only **after the change
  commits**, so a rolled-back change never texts anyone.
- **No amounts, IDs, beneficiary names or health details** in either (FR-N-04).
- `SmsSender` decides per message whether it may really leave: **mock** (no credentials: kept in the
  outbox), **demo-blocked** (credentials set but a demo environment: nothing real is sent, so made-up
  numbers are never texted) or **live** (EgoSMS, optionally to an allow-list only).
- **Retry (Day 8, tested):** a failed SMS is tried again twice within the hour (5 minutes,
  then 15 after the last try), then left as failed; the same message is already in the app.

## Tests

`SharedWebTests` (10), `SmsTests` (10).
