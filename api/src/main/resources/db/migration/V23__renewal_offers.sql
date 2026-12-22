-- V23: renewal offers (FR-M-07; SDD 3.7.4 ii). A renewal is an application that renews a policy,
-- so it is quoted, confirmed, signed and paid like any other.
alter table applications add column renews_policy_id uuid references policies (id);
-- One renewal offer per policy, so the daily job can run again safely
create unique index ux_applications_renews on applications (renews_policy_id) where renews_policy_id is not null;
-- Why the price or the cover changed, in the underwriter's words
alter table quotes add column renewal_note text;
