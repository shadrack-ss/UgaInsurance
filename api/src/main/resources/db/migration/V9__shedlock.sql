-- V9: ShedLock's lock table, so only one copy of each scheduled job runs at a time (SDD 2.4).
-- A system table like flyway_schema_history: no insurer_id.

create table shedlock (
    name        varchar(64)  primary key,
    lock_until  timestamptz  not null,
    locked_at   timestamptz  not null,
    locked_by   varchar(255) not null
);
