-- V5: mobile money payments and the idempotency store (SDD 3.2.3, 3.5; SRS FR-M-*, EIR-01, EIR-02, NFR-R-01, NFR-R-04)

-- One mobile money collection. Money goes to the insurer's merchant account; UgaInsurance holds none.
-- Initiated -> Pending -> Successful | Failed (provider said no) | Timed out (no answer in 10 minutes).
-- A retry is a new row; only a Successful payment activates a policy.
create table payments (
    id                   uuid primary key default gen_random_uuid(),
    insurer_id           uuid not null references insurers (id),
    policy_id            uuid not null references policies (id),
    payment_schedule_id  uuid references payment_schedule (id),
    client_id            uuid not null references clients (id),
    payer_phone          text not null,
    amount_ugx           bigint not null check (amount_ugx > 0),
    provider             text not null check (provider in ('mtn', 'airtel')),
    reference            text not null unique,       -- our reference sent to the provider
    provider_reference   text unique,                -- the provider's transaction ID
    status               text not null default 'initiated' check (status in ('initiated', 'pending', 'successful', 'failed', 'timed_out')),
    failure_reason       text,
    receipt_no           text unique,
    initiated_at         timestamptz not null default now(),
    paid_at              timestamptz,
    timed_out_at         timestamptz,
    last_checked_at      timestamptz,                -- reconciliation job keeps checking for 24 hours
    created_at           timestamptz not null default now(),
    updated_at           timestamptz,
    check (status <> 'successful' or paid_at is not null)
);
create index ix_payments_policy on payments (policy_id);
create index ix_payments_open on payments (insurer_id, status, initiated_at) where status in ('initiated', 'pending', 'timed_out');
-- An instalment can be paid only once
create unique index ux_payments_schedule_paid on payments (payment_schedule_id) where status = 'successful';

-- Stored responses for requests carrying an Idempotency-Key, kept 24 hours (SDD 3.5)
create table idempotency_keys (
    id               uuid primary key default gen_random_uuid(),
    insurer_id       uuid not null references insurers (id),
    owner_type       text not null check (owner_type in ('client', 'staff')),
    owner_id         uuid not null,
    key              text not null,
    request_hash     text not null,               -- same key with a different body is refused
    response_status  int,
    response_body    jsonb,
    created_at       timestamptz not null default now(),
    expires_at       timestamptz not null default now() + interval '24 hours',
    unique (owner_type, owner_id, key)
);
create index ix_idempotency_keys_expiry on idempotency_keys (expires_at);
