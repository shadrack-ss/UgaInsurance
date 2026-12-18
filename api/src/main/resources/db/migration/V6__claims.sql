-- V6: claims, their history, documents, findings and messages (SDD 3.1.1, 3.2.4; SRS FR-C-*)

-- One claim on a policy (9 states, SDD 3.2.4; Draft lives only on the phone).
-- A late claim is accepted and marked late; the system never auto-declines.
create table claims (
    id                    uuid primary key default gen_random_uuid(),
    insurer_id            uuid not null references insurers (id),
    policy_id             uuid not null references policies (id),
    client_id             uuid not null references clients (id),
    assigned_to           uuid references staff_users (id),
    claim_no              text not null,
    client_draft_id       text not null,             -- phone-generated ID; a retried sync reuses the claim
    type                  text not null,             -- one of products.claim_types
    status                text not null default 'reported' check (status in (
                              'reported', 'documents_requested', 'under_assessment',
                              'decline_awaiting_approval', 'approved', 'declined', 'paid', 'closed')),
    incident_at           timestamptz not null,
    location              geography(Point, 4326),
    description           text not null,
    amount_claimed_ugx    bigint check (amount_claimed_ugx >= 0),
    amount_approved_ugx   bigint check (amount_approved_ugx >= 0),
    excess_applied_ugx    bigint check (excess_applied_ugx >= 0),
    decision_clause       text,                      -- every decline cites the policy clause (FR-C-05)
    decision_reason       text,
    deadline              date not null,             -- incident date + claim_notice_days
    late                  boolean not null default false,
    reported_at           timestamptz not null default now(),
    stage_entered_at      timestamptz not null default now(),
    target_due_at         timestamptz,
    -- Documents requested: what and by when; the target clock pauses (FR-C-10)
    docs_request_note     text,
    docs_due_at           timestamptz,
    clock_paused_seconds  bigint not null default 0,
    overdue_reason        text,                      -- written reason shown to the client (FR-C-05)
    decided_at            timestamptz,
    paid_at               timestamptz,
    review_requested_at   timestamptz,               -- within 30 days of the decision (FR-C-12)
    closed_at             timestamptz,
    created_at            timestamptz not null default now(),
    updated_at            timestamptz,
    unique (insurer_id, claim_no),
    unique (client_id, client_draft_id),
    check (status <> 'declined' or decision_clause is not null)
);
create index ix_claims_policy on claims (policy_id);
create index ix_claims_queue on claims (insurer_id, status, stage_entered_at);
create index ix_claims_assigned on claims (assigned_to) where assigned_to is not null;

-- Append-only history: every status change writes one row (NFR-R-05)
create table claim_events (
    id           uuid primary key default gen_random_uuid(),
    insurer_id   uuid not null references insurers (id),
    claim_id     uuid not null references claims (id),
    from_status  text,
    to_status    text not null,
    actor_type   text not null check (actor_type in ('client', 'staff', 'system')),
    actor_id     uuid,
    reason       text,
    at           timestamptz not null default now()
);
create index ix_claim_events_claim on claim_events (claim_id, at);

-- Photos and documents on a claim, with time, GPS and hash (FR-C-03)
create table claim_documents (
    id          uuid primary key default gen_random_uuid(),
    insurer_id  uuid not null references insurers (id),
    claim_id    uuid not null references claims (id),
    file_id     uuid not null references files (id),
    kind        text not null check (kind in (
                    'damage_photo', 'police_report', 'medical_report', 'invoice',
                    'driving_permit', 'adjuster_report', 'document', 'other')),
    gps         geography(Point, 4326),
    taken_at    timestamptz,
    hash        text,
    created_at  timestamptz not null default now()
);
create index ix_claim_documents_claim on claim_documents (claim_id);

-- Findings of a loss adjuster, assessor or investigator, recorded by the claims officer.
-- These parties have no accounts (FR-C-14, SDD 5.2.2).
create table claim_findings (
    id              uuid primary key default gen_random_uuid(),
    insurer_id      uuid not null references insurers (id),
    claim_id        uuid not null references claims (id),
    party_type      text not null check (party_type in ('loss_adjuster', 'loss_assessor', 'investigator')),
    party_name      text not null,
    report_file_id  uuid references files (id),
    report_date     date not null,
    recommendation  text not null,
    recorded_by     uuid not null references staff_users (id),
    created_at      timestamptz not null default now()
);
create index ix_claim_findings_claim on claim_findings (claim_id);

-- Messages between the client and claims staff on a claim (FR-C-06)
create table messages (
    id           uuid primary key default gen_random_uuid(),
    insurer_id   uuid not null references insurers (id),
    claim_id     uuid not null references claims (id),
    sender_type  text not null check (sender_type in ('client', 'staff')),
    sender_id    uuid not null,
    body         text not null,
    sent_at      timestamptz not null default now(),
    read_at      timestamptz
);
create index ix_messages_claim on messages (claim_id, sent_at);
