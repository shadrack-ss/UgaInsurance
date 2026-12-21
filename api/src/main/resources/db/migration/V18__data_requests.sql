-- V18: what data requests need beyond V7 (Day 9; SRS FR-A-05, FR-S-13; SDD 3.7)

-- A correction about health answers cannot be made by the compliance officer, who has no health permission:
-- it is routed to an underwriter or claims officer who has it (FR-S-13)
alter table data_request
    add column health          boolean not null default false,
    add column routed_to_id    uuid references staff_users (id),
    -- The compiled copy, encrypted, health answers included. It is read only through the signed link sent
    -- by SMS, so the compliance officer never sees it.
    add column copy_enc        bytea,
    add column copy_ready_at   timestamptz,
    add column downloaded_at   timestamptz;
create index ix_data_request_routed_to on data_request (routed_to_id);
