# Content and configuration (`content`, `configuration`)

## Why

What a client reads is what they later sign, so it is written, checked and frozen with care. The
content editor writes plain-language cards; compliance approves; the version a client read is stored
with their confirmation and never changes (SDD 3.2.1, NFR-C-01).

## The rules

- **A version moves** Draft → In review → Approved → Published → Retired. The editor and the approver
  are never the same person; a published version is frozen by the database, and an edit starts a new
  draft. A client who began reading keeps their version, so a retired one stays readable by its id.
- **A card has at most 60 words** (NFR-U-01), counting body, points and example, and names the clauses
  it summarises. Critical cards carry a comprehension check (at least 3 per version).
- **Conflict flags:** a term in both a "covered" and a "not covered" card of one version is flagged
  (FR-S-08). A term is a word of five letters or more that is not common; plurals match. A few false
  alarms are fine; a missed contradiction is not. Compliance resolves each one before approving.
- **Changing a live product** (days to report a claim, payment frequencies, grace days) is a
  versioned `config_version`, approved by someone who did not ask, and applied from its publish date
  by `ContentPublishJob` (FR-S-10).
- **Modules switch on per insurer** (`InsurerDirectory`, cached a minute).

## Claim types

A product's `claim_types` (JSON) says what can be claimed on it, whether it describes an illness or
injury (`health`), and the checklist for each. `PublishedContent.claimRules` hands it to `claims`.

## Tests

`ContentWorkflowTests` (12), `LearnTests` for what clients read.
