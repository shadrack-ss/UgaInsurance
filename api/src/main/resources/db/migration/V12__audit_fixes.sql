-- V12: gaps found in the Day 1-3 requirements audit (docs/AUDIT_DAYS_1-3.md)

-- A confirmed SMS code gives one ticket, usable once (SDD 5.2.1): the ticket names its code row.
-- The requesting IP address lets the API limit codes per sender as well as per number.
alter table otp_codes
    add column ticket_used_at timestamptz,
    add column requested_ip   text;
create index ix_otp_codes_ip on otp_codes (requested_ip, created_at) where requested_ip is not null;

-- NFR-U-01: every card is reviewed by a plain-language editor before publication, and that
-- reviewer is not the person who wrote the version.
alter table content_versions
    add column plain_language_reviewed_by uuid references staff_users (id),
    add column plain_language_reviewed_at timestamptz,
    add constraint ck_content_versions_plain_language_reviewer
        check (plain_language_reviewed_by is null or plain_language_reviewed_by <> created_by);
create index ix_content_versions_plain_language_reviewed_by on content_versions (plain_language_reviewed_by);

-- FR-S-10: a change to a product's rules is a config_version that compliance approves and that
-- applies from a publish date; this records when it was applied.
alter table config_version add column published_at timestamptz;
create unique index ux_config_version_open on config_version (insurer_id, kind, entity_id)
    where status in ('draft', 'pending_approval', 'approved');
-- A refused change is kept as history, not reopened
alter table config_version drop constraint config_version_status_check;
alter table config_version add constraint config_version_status_check
    check (status in ('draft', 'pending_approval', 'approved', 'published', 'rejected'));
