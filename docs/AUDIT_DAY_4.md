# Requirements check — Day 4, Learn (19 Dec 2026)

Each requirement that DEVELOPMENT_PLAN.md maps to Day 4 was checked against SRS v1.6 and SDD v1.6,
in the same way as [the Days 1–3 audit](AUDIT_DAYS_1-3.md).

**Status:** ✅ done and tested · 🟡 partly done, the rest is on the day named · ⏳ planned for a
later day · ⚠️ needs your decision.

**Checks run:** 94 API tests (12 new in `LearnTests`), dashboard lint and build, phone app
type-check and lint. Clicked through in the browser at phone size, without an account:
catalogue → Personal Accident → every card → three checks (a wrong answer shows the right one and
the explanation) → finish screen; then offline (catalogue banner, saved cards still open); then
log-in, after which the reading made without an account was on the client's account; "This policy
was updated" on a retired version and the switch to the new one; anonymous reading times stored
against the random ID.

## Learn

| Req | What it asks | Status | Where |
|---|---|---|---|
| FR-A-02 | Browse and read cards without an account | ✅ | `GET /v1/products`, `/products/{id}/content`, `/versions/{id}` are open; welcome screen *Browse cover first*; progress kept on the phone and sent after sign-up or log-in |
| FR-L-01 | Products by category, general or life | ✅ | Catalogue with category filters (Figma 01, 01h/m/p); each product shows its category and class |
| FR-L-02 | Key-facts set plus optional detail cards | ✅ | Contents lists key facts and *More detail · optional* separately; seed Personal Accident has one optional card |
| FR-L-03 | One card at a time, forward and back, resume at the last card | ✅ | Card reader; resume = last card viewed, kept on the phone and by `PUT /v1/reading/{versionId}` |
| FR-L-04 | Read (key-fact cards, %) and Understood (x of y), optional cards not counted | ✅ | Worked out the same way on the phone and in `Reading.progressOf`; tested (3 of 8 read = 37 %, the optional card not counted) |
| FR-L-05 | One-tap check on each critical card; after a wrong answer the right one is marked with an explanation; the client continues | ✅ | Quick check (Figma 03a–03g); only the first try counts; works offline |
| FR-L-06 | Each card names its clauses; full wording before signing and in My policies | 🟡 | Clause shown on every card; *Read the full policy wording* from contents and finish screens. The summary before signing is Day 6, and My policies is Day 6 |
| FR-L-07 | Rights cards: insurer, IRA, Insurance Appeals Tribunal | ✅ | A required card (checklist, Day 3) shown in the reader; both seed products have one |
| FR-L-09 | Time per card against a random device ID, separate from the account | ✅ | `POST /v1/reading/events`; the phone uses its own random reading ID, never the login device ID; capped at 1 hour a card |
| FR-L-12 | Contents screen: cards, which are read, which is next, progress | ✅ | Figma 58, with *about N min left* |
| FR-L-13 | Finish screen: scores, three points, then Apply, Save my place, Ask a question | 🟡 | Figma 59. *Save my place* works. Without an account, Apply and Ask lead to sign-up. Signed in, they say plainly that applying opens on Day 5 and questions come later (FR-L-14) |
| FR-L-08 | Insurance terms in a card open their glossary entry when tapped | ✅ (added 19 Dec) | Terms used in a card are marked with a dotted underline; tapping opens the sheet (Figma "Overlay · Glossary: excess"): plain definition, what it means on this product, other name, link to the card that covers it. Entries travel with the version, so they work offline. `glossary_terms`, `glossary_examples` (V14); 10 seed terms. Editing the glossary on the dashboard comes with Setup (Day 9) |
| FR-L-10, FR-L-11 | Images and video, card parts a/b/c | ⏳ Later | As planned. Products show a category banner in place of a picture |

## Non-functional and design rules

| Rule | What it asks | Status | Where |
|---|---|---|---|
| NFR-AV-02 | Cards already opened can be read with no network | ✅ | Catalogue, opened versions and wording are saved on the phone (AsyncStorage); offline banner (Figma 01o); checks work offline; progress is sent when back online |
| NFR-P-01 | A card opens within 2 s on 1 Mbit/s 3G | 🟡 | One request per product (about 5 KB for 9 cards, not yet compressed), the full wording fetched only when asked for, cards opened from the phone after that. Not yet measured on 3G (planned Later) |
| NFR-M-01 | Published content reaches the app with no update | ✅ | The app reads published versions from the API |
| NFR-L-01 | English, Luganda, Runyankole, Swahili | 🟡 | `?lang=` with English when a product is not translated yet (tested); no translations are seeded |
| NFR-U-03 | 360 px, text scaling, contrast, screen-reader labels | 🟡 | Checked at 375 px with no sideways scrolling; labels on scores, cards, options and tabs. Text scaling and TalkBack not yet tried on a phone |
| SDD 3.2.1 v | A client mid-read keeps their version; "This policy was updated" | ✅ | A retired version stays readable by id (tested); the contents screen shows the note and offers the new version |
| SDD 3.2.1 vi | Time per card and check answers against a random ID, aggregated nightly | 🟡 | Stored ✅. The nightly totals feed the reading analytics screen (FR-S-07), planned Later |
| SRS 3.3 level 1 | Browsing data kept 12 months, then deleted | ✅ | Nightly `ReadingAnalyticsCleanupJob` (tested) |
| FR-A-04 | Reading analytics off by default for clients | ✅ | A signed-in client with analytics off sends nothing: the phone drops its queue and the API drops anything sent (tested). A locked phone with an account waits until it is unlocked |
| SDD 2.2 | Modules talk through service interfaces | ✅ | Learn uses `content.PublishedContent` and `privacy.Consents`; `ModuleStructureTests` passes |

## Choices made, for your review

1. **Read % counts key-fact cards only.** The SRS says this (FR-L-04). SDD 3.5 says "cards in the
   version", which would count optional cards, so I followed the SRS. SDD 3.5 could be aligned.
2. **Check answers travel with the cards** so checks work offline (NFR-AV-02). Someone determined
   could see the answers in the app's data. These are learning checks, not an exam, so I think
   that is fine.
3. ⚠️ **Reading done before logging in, on an account with analytics off, is not sent.** Strictly,
   browsing without an account is level 1 data and could be kept. But it is the same person, and
   they said no, so the phone drops it. Say if you want it the other way.

## Still open after Day 4

- Apply (Day 5) and the summary before signing with the full wording (Day 6) close the 🟡 items
  on FR-L-06 and FR-L-13.
- Try the Learn screens on an Android phone: offline, text size and TalkBack.
