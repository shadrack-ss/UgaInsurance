# UgaInsurance

A mobile platform that lets clients understand an insurance policy before they sign, then apply,
pay and claim from their phones. Design: [docs/](docs/) (SRS 1.6, SDD 1.6, UML).
Plan: [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md). Requirements audit: [docs/AUDIT_DAYS_1-3.md](docs/AUDIT_DAYS_1-3.md). Schema and entities: [docs/SCHEMA_GUIDE.md](docs/SCHEMA_GUIDE.md).

## Layout
| Folder | What |
|---|---|
| `api/` | Spring Boot 4.2, Java 21, Maven — one module per package (`ug.ugainsurance.<module>`) |
| `mobile/` | Client app: Expo (React Native, TypeScript) — Android, and a browser for demos |
| `dashboard/` | Staff dashboard: React + Vite + TypeScript |
| `infra/` | docker-compose for local services |
| `docs/` | Requirements, design, diagrams, schema guide |

## Run locally
Needs Java 21, Node 24 and Docker.

```bash
cp infra/.env.example infra/.env
docker compose -f infra/docker-compose.yml up -d
```

API (port 8080; the `dev` profile seeds a `demo` insurer):
```bash
cd api && ./mvnw spring-boot:run
```

Staff dashboard (port 5173):
```bash
cd dashboard && npm install && npm run dev
```

Client app in a browser (port 8081), or press `a` for the Android emulator:
```bash
cd mobile && npm install && npx expo start --web
```

| Address | What |
|---|---|
| <http://localhost:8080/swagger-ui.html> | API documentation |
| <http://localhost:8080/actuator/health> | Health check |
| `localhost:5434` | Database `ugainsurance`, user `ugainsurance`, password `ugainsurance_dev` (dev only) |
| <http://localhost:8180/admin> | Keycloak (staff sign-in), admin `admin` / `admin_dev`; realm `ugainsurance` with the 7 roles and demo staff users (passwords in `infra/keycloak/ugainsurance-realm.json`) |
| <http://localhost:8080/actuator/info> | Shows the SMS mode: `mock`, `demo-blocked`, `live` or `live (allow-list of N)` |

## Tests
```bash
./api/mvnw -f pom.xml verify
```
Needs the database running. GitHub Actions runs the same on every push.

## SMS (EgoSMS)
SMS goes through EgoSMS (Pahappa Comms), the same gateway as Mama Care. Without credentials it stays
in **mock** mode: messages are kept in memory and listed at `GET /dev/sms/outbox` (dev profile only).

To send real SMS locally, copy `api/.env.example` to `api/.env` (git ignores it) and fill in
`EGOSMS_USERNAME`, `EGOSMS_PASSWORD` and **your own number** in `SMS_ALLOWLIST`. Local data is made
up, so real SMS reaches only allow-listed numbers; with no list, nothing real is sent. Then:

```bash
curl -X POST localhost:8080/dev/sms/test -H 'Content-Type: application/json' \
  -d '{"to": "07XXXXXXXX", "message": "UgaInsurance test"}'
```

Production sets `SMS_DEMO_ENVIRONMENT=false`. An account made on EgoSMS's newer platform also needs
`EGOSMS_API_URL=https://comms.egosms.co/api/v1/json/`.

## Signing in (Day 2)

**Clients (phone app).** Welcome → phone and SMS code → name → privacy summary → consents → 4-digit
PIN. In mock SMS mode the code is in `GET /dev/sms/outbox`. Log-in is phone + PIN; a phone the
account has not seen also needs an SMS code. "Forgot your PIN?" sends a code, then a new PIN ends the
sessions on other phones. Five wrong PINs lock log-in for 30 minutes.

**Staff (dashboard).** "Sign in with your organisation account" goes to the local Keycloak at
`localhost:8180`. The ten demo staff (usernames such as `underwriter`, `claims.officer`,
`administrator`) and their dev-only password are in `infra/keycloak/ugainsurance-realm.json`.
The API lets a staff token in only when the email is verified and in the insurer's domain, and the
provider's user ID is linked to a `staff_users` row; anyone else sees "No access yet".

After changing the realm file, re-import it: `docker compose -f infra/docker-compose.yml up -d --force-recreate keycloak`.

**Secrets.** Outside the dev profile the API refuses to start without `CLIENT_TOKEN_SECRET` (signs
client tokens, 32+ bytes) and `PIN_PEPPER` (mixed into PIN and code hashes, kept outside the database).
From Day 5 it also needs `FIELD_KEY` and `HEALTH_KEY` (32 random bytes each in Base64, `openssl rand -base64 32`;
National ID numbers and health answers are encrypted with them, health with its own key), `FILE_LINK_SECRET`
(signs the 15-minute file links) and `FILES_DIR` (where uploads are kept until object storage is chosen).
From Day 6 it also needs `MOMO_CALLBACK_SECRET` (shared with the mobile money provider; every payment
callback must carry an HMAC-SHA256 signature made with it).

## Content (Day 3)

Sign in as `content.editor` → **Content** → *New version* on Motor Third Party copies the live
cards into a draft; edit, **Save**, **Submit for review**. Then sign in as `compliance.officer` →
**Approvals** → *Review*: resolve each conflict flag (a term on both a covered and a not-covered
card) and **Publish**, which retires the previous version. Nobody can approve their own work, and
a published version can never be edited (the database refuses it). **Setup** lists products and
lets an administrator or content editor add one.

## Learn (Day 4)

Open the phone app and tap **Browse cover first**: no account is needed. Pick a product, read
one card at a time, answer the quick checks and finish to see Read % and Understood. Your place
is kept on the phone; after you sign up or log in it moves to your account. Opened cards stay
readable with no network. The seed publishes Motor Third Party and Personal Accident (demo text).
See [the Day 4 check](docs/AUDIT_DAY_4.md).

## Apply (Day 5)

On the phone, finish reading a product and tap **Apply for this cover** (log in first). The form
comes from the product's insurer-defined fields, with *Why we ask* under each material question;
then who receives the payout (Funeral Cover requires it, shares total 100%), photos taken in the
app with time and place, and the declaration. **Save draft** keeps it for later.

On the dashboard, sign in as `underwriter` → **Applications** → *Review*: issue a quote, ask for
information (the waiting clock pauses), or propose a decline, which `underwriter2` must agree to
in **Approvals** before the client is told. `underwriter` holds the health-data permission;
`underwriter2` does not, so health answers stay hidden from them. The seed adds Funeral Cover
(demo figures, not an offer) and proposal forms for all three products. Uploaded files are kept in
`~/.ugainsurance/files` in development. See [the Day 5 check](docs/AUDIT_DAY_5.md).

## Sign and pay (Day 6)

When a quote is ready, open the application on the phone → **Review and sign**. The one-screen
summary shows what is covered and not covered, who receives the payout and the premium for each
way to pay. Tick that you have read it and tap **Confirm and sign with SMS code**: the code goes to
your registered number (in development, read it at `GET /dev/sms/outbox`). It works for 5 minutes
and only for that summary; three wrong codes lock signing for 30 minutes. Signing creates the
policy, *Waiting for the first payment*.

Then pay with MTN MoMo or Airtel Money. Mobile money is mocked: in development the pay screen
shows a **Test prompt** where you approve, decline or say there is no balance, as the payer would
on their phone. The answer comes back as a signed callback (`POST /v1/hooks/mobile-money/{provider}`),
checked like a real one. Approving starts cover, sets out the instalments and sends the receipt
number by SMS. A prompt nobody answers is marked *No answer yet* after 10 minutes, and the
reconciliation job keeps checking it for 24 hours. See [the Day 6 check](docs/AUDIT_DAY_6.md).

## Claims (Day 7)

With an active policy, open **Claims → Report a claim** (or **Report a claim** on the policy). Pick what
happened and the day it happened: the screen shows the date to report by, counted from that day,
and the documents to have ready. A claim reported after its deadline is accepted and marked late;
nothing declines it for lateness. The phone makes one draft ID per claim and sends it as the
`Idempotency-Key`, so sending twice never makes two claims. Photos of damage must be taken in the
app (they carry time and place); other documents are picked from the phone.

Staff: a claims officer (`claims.officer@…`) opens **Claims**, takes a claim, asks for documents (the
target clock stops until the client replies), records what an adjuster found, then approves with the
assessed loss and excess or proposes a decline that names the policy clause. Above the officer's
limit (UGX 2,000,000 in the demo) the claim stays *Under assessment* until a claims manager agrees in
**Approvals**; a decline needs a second officer. `claims.officer@…` holds the health-data permission and
`claims.officer2@…` does not, so a claim with health details is hidden from the second one. Paying out
by mobile money comes later: the manager marks an approved claim as paid with a reference. The
demo claim types and checklists are in `R__dev_seed_claims.sql`.

## Days 8 to 10: follow-up, operations and the finish

Day 8 added the offline claim draft (kept encrypted on the phone and sent when the signal returns), the stage
tracker with written reasons, and follow-up jobs for late instalments and unanswered prompts. Day 9 added the
staff operations screens: **Clients** (every opening of a record needs a reason), **Audit log**, **Export** (CSV
for the core system), **Team** (roles, limits, the health permission), **Staff sign-in**, **Payments** (failed
payments, money that matched nothing, policies by state), **Complaints**, **Data requests**, and editing of
payment rules and claim types on **Setup → Products**. Anything that changes who may do what needs a second
administrator in **Approvals**. Module notes are in [docs/modules/](docs/modules/).

Day 10 added one test that runs the whole demo through the API
([FullJourneyTests](api/src/test/java/ug/ugainsurance/journey/FullJourneyTests.java)), a demo seed for the staff
screens (`api/src/main/resources/db/dev/R__dev_seed_demo.sql`), the demo script ([DEMO.md](DEMO.md)) and a count
of the requirements delivered:

```bash
python3 scripts/must-count.py
```

It reads Appendix A of the plan and prints the Musts delivered in full, in part and later. Today: **53 of 58
functional Musts** in full, 4 partial (push messages, the messages/FAQ/branding screens, refunds, staff invites
through Keycloak) and 1 later (renewal offers); **21 of 26** non-functional and interface Musts, the rest being
measured or user-tested after the deadline.

## API conventions
- Every `/v1` request belongs to an insurer: send `X-Insurer: <code>` (dev default: `demo`).
- Errors share one shape: `{ "code": "...", "message": "...", "field": "..." }` (plus RFC 9457 fields).
- POST requests that create claims, applications or payments send an `Idempotency-Key`; a retry
  returns the first response with `Idempotency-Replayed: true`.
