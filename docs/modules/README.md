# Module notes

One note per module of the API, written the way a feature plan is: **why** the module exists, **the
rules** it has to keep, **what it reuses**, **how it is built** (states, tables, endpoints), and **what
it deliberately does not do**. The code comments say the same things next to the lines they explain;
these notes are for reading the module through once, before opening it.

| Note | Module(s) | Days |
|---|---|---|
| [accounts](accounts.md) | `accounts`, `privacy` | 2 |
| [content](content.md) | `content`, `configuration` | 3 |
| [learn](learn.md) | `learn` | 4 |
| [applications](applications.md) | `applications` | 5, 6 |
| [payments](payments.md) | `payments` | 6, 8 |
| [claims](claims.md) | `claims` | 7 |
| [staff](staff.md) | `staff`, `audit` | 2, 3 |
| [platform](platform.md) | `shared`, `files`, `notifications` | 1, 5, 8 |

The requirements are in the SRS and SDD v1.6 (`docs/`); `DEVELOPMENT_PLAN.md` says which day built
what; `SCHEMA_GUIDE.md` explains the tables. When a note and the SDD disagree, the SDD's text and data
model rule (SDD 3.12).

## Rules every module follows

- **One insurer per request.** Every table has `insurer_id`; a query always names it
  (`InsurerContext.require()`). A job that works across insurers sets it per item with `callAs`.
- **Modules talk through public services only.** `ModuleStructureTests` fails the build if one reaches
  into another's `domain`, `infrastructure` or `web` packages.
- **A rule lives in one service.** Controllers only parse and hand over, so the rule holds however it is
  reached.
- **A state machine refuses undeclared moves**, and every move writes an event row and an audit entry
  (SDD 3.2).
- **Messages carry no amounts, IDs or health details** (FR-N-04): they say that something changed and
  to open the app.
- **The database is the second lock.** Checks and triggers refuse what a service gets wrong, so a bug is
  an error, not bad data.
- [Complaints and data requests](complaints-and-data-requests.md): the two Day 9 modules
