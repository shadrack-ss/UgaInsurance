-- V4: files, proposal forms, applications, quotes, confirmations, signing, policies
-- (SDD 3.1.1, 3.2.2, 3.7.2; SRS FR-P-*, FR-M-02, FR-M-05, FR-M-06)

-- Metadata for a stored file; the bytes are in object storage (SDD 3.1.1)
create table files (
    id                  uuid primary key default gen_random_uuid(),
    insurer_id          uuid not null references insurers (id),
    storage_key         text not null unique,
    content_type        text not null,
    size_bytes          bigint not null check (size_bytes > 0),
    sha256              text,                        -- image hash, for later fraud rules (SDD 6.5 ii)
    scan_status         text not null default 'pending' check (scan_status in ('pending', 'clean', 'infected', 'failed')),
    uploaded_by_client  uuid references clients (id),
    uploaded_by_staff   uuid references staff_users (id),
    created_at          timestamptz not null default now(),
    check (uploaded_by_client is null or uploaded_by_staff is null)
);

-- Insurer-defined proposal form fields (FR-P-01, FR-P-03)
create table proposal_fields (
    id                uuid primary key default gen_random_uuid(),
    insurer_id        uuid not null references insurers (id),
    product_id        uuid not null references products (id),
    position          int not null check (position > 0),
    field_key         text not null,
    label             text not null,
    field_type        text not null check (field_type in ('text', 'number', 'date', 'select', 'boolean', 'photo', 'document')),
    required          boolean not null default true,
    options           jsonb,                        -- for select fields
    is_material_fact  boolean not null default false,
    why_asked         text,                         -- shown with every material-fact question (FR-P-03)
    is_health         boolean not null default false, -- answers stored encrypted, health key (SRS 3.3 rule i)
    active            boolean not null default true,
    created_at        timestamptz not null default now(),
    updated_at        timestamptz,
    unique (product_id, field_key),
    check (not is_material_fact or why_asked is not null)
);

-- A client's request for cover (12 states, SDD 3.2.2). The answers are not the contract; the quote is.
create table applications (
    id                     uuid primary key default gen_random_uuid(),
    insurer_id             uuid not null references insurers (id),
    client_id              uuid not null references clients (id),
    product_id             uuid not null references products (id),
    content_version_id     uuid references content_versions (id),  -- the version the client read
    assigned_to            uuid references staff_users (id),
    answers                jsonb not null default '{}'::jsonb,
    health_answers_enc     bytea,
    status                 text not null default 'draft' check (status in (
                               'draft', 'submitted', 'info_requested', 'visit_booked',
                               'decline_awaiting_approval', 'declined', 'quoted', 'expired',
                               'confirmed', 'withdrawn', 'signed', 'active')),
    submitted_at           timestamptz,
    -- Information requested: what, why, by when; the waiting clock pauses (FR-P-12)
    info_request_note      text,
    info_requested_at      timestamptz,
    info_due_at            timestamptz,
    clock_paused_seconds   bigint not null default 0,
    -- Decline: plain reason, guideline, when to reapply (FR-P-13)
    decision_reason        text,
    decline_guideline      text,
    reapply_after          date,
    withdrawn_at           timestamptz,
    created_at             timestamptz not null default now(),
    updated_at             timestamptz
);
create index ix_applications_client on applications (client_id);
create index ix_applications_queue on applications (insurer_id, status, submitted_at);
create index ix_applications_assigned on applications (assigned_to) where assigned_to is not null;

-- Uploads on an application: ID, photos with time and GPS, documents (FR-P-02)
create table application_documents (
    id              uuid primary key default gen_random_uuid(),
    insurer_id      uuid not null references insurers (id),
    application_id  uuid not null references applications (id),
    file_id         uuid not null references files (id),
    field_key       text,                          -- which proposal field it answers, if any
    kind            text not null check (kind in ('national_id', 'photo', 'logbook', 'document', 'info_reply', 'other')),
    gps             geography(Point, 4326),
    taken_at        timestamptz,
    created_at      timestamptz not null default now()
);
create index ix_application_documents_application on application_documents (application_id);

-- The underwriter's offer. Every quote is issued by an underwriter; a signed quote is frozen (FR-P-04, FR-P-06)
create table quotes (
    id                 uuid primary key default gen_random_uuid(),
    insurer_id         uuid not null references insurers (id),
    application_id     uuid not null references applications (id),
    issued_by          uuid not null references staff_users (id),
    premium_ugx        bigint not null check (premium_ugx > 0),  -- yearly premium
    insured_summary    text not null,                -- what is insured
    terms              jsonb not null,               -- {"benefits": [], "limits": [], "conditions": [], "exclusions": []}
    sum_insured_ugx    bigint not null check (sum_insured_ugx > 0),
    excess_ugx         bigint not null check (excess_ugx >= 0),
    -- One entry per allowed frequency: [{"frequency": "monthly", "instalment_ugx": 0, "payments": 12, "total_ugx": 0}]
    frequency_options  jsonb not null,
    cover_start        date not null,
    valid_until        date not null,
    status             text not null default 'issued' check (status in ('issued', 'confirmed', 'signed', 'expired', 'superseded')),
    superseded_by      uuid references quotes (id),
    signed_at          timestamptz,
    created_at         timestamptz not null default now()
);
create index ix_quotes_application on quotes (application_id);

-- Proof a client saw and accepted a quote: the exact content version shown (settles disputes, NFR-C-01)
create table confirmations (
    id            uuid primary key default gen_random_uuid(),
    insurer_id    uuid not null references insurers (id),
    quote_id      uuid not null unique references quotes (id),
    version_id    uuid not null references content_versions (id),
    confirmed_by  uuid not null references clients (id),
    frequency     text not null check (frequency in ('monthly', 'quarterly', 'half_yearly', 'yearly')),
    confirmed_at  timestamptz not null default now(),
    signed_at     timestamptz
);

-- E-signature evidence (FR-P-07, FR-P-10): code hashed, 5 minutes, 3 tries then 30-minute lock
create table signing_record (
    id                   uuid primary key default gen_random_uuid(),
    insurer_id           uuid not null references insurers (id),
    application_id       uuid not null references applications (id),
    confirmation_id      uuid not null references confirmations (id),
    summary_version      uuid not null references content_versions (id),  -- the version the code is bound to
    phone                text not null,
    device               text,
    sim_check            text not null default 'not_available' check (sim_check in ('not_available', 'passed', 'recent_swap')),
    code_hash            text not null,
    expires_at           timestamptz not null,
    attempts             int not null default 0 check (attempts between 0 and 3),
    locked_until         timestamptz,
    signed_at            timestamptz,
    created_at           timestamptz not null default now()
);
create index ix_signing_record_application on signing_record (application_id);

-- The contract. Created at signing as awaiting_payment, so the client can see that cover
-- starts only after payment (FR-M-02); becomes active when the payment is confirmed.
create table policies (
    id                  uuid primary key default gen_random_uuid(),
    insurer_id          uuid not null references insurers (id),
    confirmation_id     uuid not null unique references confirmations (id),
    client_id           uuid not null references clients (id),
    product_id          uuid not null references products (id),
    content_version_id  uuid not null references content_versions (id),  -- policies keep the version they signed
    number              text not null,
    start_date          date not null,
    end_date            date not null,
    frequency           text not null check (frequency in ('monthly', 'quarterly', 'half_yearly', 'yearly')),
    status              text not null default 'awaiting_payment' check (status in (
                            'awaiting_payment', 'active', 'grace_period', 'paused', 'cancelled', 'expired')),
    activated_at        timestamptz,
    grace_until         date,
    paused_at           timestamptz,
    cancelled_at        timestamptz,
    cancel_reason       text,
    created_at          timestamptz not null default now(),
    updated_at          timestamptz,
    unique (insurer_id, number),
    check (end_date > start_date)
);
create index ix_policies_client on policies (client_id);
create index ix_policies_status on policies (insurer_id, status);

-- Instalments due on a policy (FR-M-05, FR-M-06)
create table payment_schedule (
    id          uuid primary key default gen_random_uuid(),
    insurer_id  uuid not null references insurers (id),
    policy_id   uuid not null references policies (id),
    due_date    date not null,
    amount_ugx  bigint not null check (amount_ugx > 0),
    status      text not null default 'due' check (status in ('due', 'paid', 'late')),
    reminded_at timestamptz,
    created_at  timestamptz not null default now(),
    unique (policy_id, due_date)
);
create index ix_payment_schedule_due on payment_schedule (insurer_id, status, due_date);
