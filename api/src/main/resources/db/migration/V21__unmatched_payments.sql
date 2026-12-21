-- V21: money that arrived and matched no payment (Day 9; SRS FR-S-16)
-- A provider callback says "paid" for a reference we never issued, or a client paid from another number. The money
-- is real, so it is kept here until a person matches it to a policy or marks it to be refunded.
create table unmatched_payment (
    id                  uuid primary key default gen_random_uuid(),
    insurer_id          uuid not null references insurers (id),
    provider            text not null check (provider in ('mtn', 'airtel')),
    reference           text,                       -- the reference the provider quoted
    provider_reference  text,
    amount_ugx          bigint,
    payer_phone         text,
    status              text not null default 'open' check (status in ('open', 'matched', 'refund_due')),
    matched_payment_id  uuid references payments (id),
    handled_by          uuid references staff_users (id),
    note                text,
    received_at         timestamptz not null default now(),
    handled_at          timestamptz
);
create index ix_unmatched_payment_queue on unmatched_payment (insurer_id, status, received_at);
create index ix_unmatched_payment_payment on unmatched_payment (matched_payment_id);
create index ix_unmatched_payment_handled_by on unmatched_payment (handled_by);
