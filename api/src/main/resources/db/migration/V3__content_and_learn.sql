-- V3: products, versioned policy content, reading progress (SDD 3.1.1, 3.2.1; SRS FR-L-*, FR-S-04, FR-S-10)

-- One insurance product an insurer sells, with the rules that FR-S-10 manages from the dashboard
create table products (
    id                  uuid primary key default gen_random_uuid(),
    insurer_id          uuid not null references insurers (id),
    code                text not null,
    name                text not null,                     -- internal name; the client-facing title is on content_versions
    category            text not null check (category in (
                            'motor', 'fire_property', 'marine', 'personal_accident', 'health',
                            'life', 'funeral', 'agriculture', 'micro')),
    -- ERD calls this "class"; renamed because class is a Java keyword
    business_class      text not null check (business_class in ('general', 'life')),
    claim_notice_days   int not null check (claim_notice_days > 0),
    requires_national_id boolean not null default false,  -- only where KYC rules need it (SRS 3.3 rule iii)
    -- [{"frequency": "monthly", "enabled": true, "loading_pct": 5}, ...] (FR-M-05)
    payment_frequencies jsonb not null default '[]'::jsonb,
    grace_days          int not null default 30 check (grace_days >= 0),        -- FR-M-06
    pause_days          int not null default 30 check (pause_days >= 0),
    cancel_after_days   int not null default 90 check (cancel_after_days >= 0),
    -- [{"cover": "maternity", "days": 365}, ...]
    waiting_periods     jsonb not null default '[]'::jsonb,
    -- [{"type": "accident", "checklist": ["police_report", ...], "target_hours": {"reported": 48, ...}}]
    claim_types         jsonb not null default '[]'::jsonb,
    active              boolean not null default true,
    created_at          timestamptz not null default now(),
    updated_at          timestamptz,
    unique (insurer_id, code)
);

-- One version of a product's plain-language content in one language.
-- Draft -> In review -> Approved -> Published -> Retired; a published version is never edited.
create table content_versions (
    id              uuid primary key default gen_random_uuid(),
    insurer_id      uuid not null references insurers (id),
    product_id      uuid not null references products (id),
    language        text not null default 'en' check (language in ('en', 'lg', 'nyn', 'sw')),
    version_no      int not null check (version_no > 0),
    title           text not null,
    policy_wording  text,                                 -- the full legal wording, one tap away (FR-L-06)
    three_points    jsonb not null default '[]'::jsonb,   -- the three points to remember (FR-L-13)
    status          text not null default 'draft' check (status in ('draft', 'in_review', 'approved', 'published', 'retired')),
    created_by      uuid not null references staff_users (id),
    submitted_by    uuid references staff_users (id),
    submitted_at    timestamptz,
    approved_by     uuid references staff_users (id),
    approved_at     timestamptz,
    published_at    timestamptz,
    retired_at      timestamptz,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz,
    unique (product_id, language, version_no),
    -- Editor and approver must be different people (FR-S-04, SDD 2.6)
    check (approved_by is null or (approved_by <> created_by and approved_by <> coalesce(submitted_by, created_by)))
);
create index ix_content_versions_product on content_versions (product_id);
-- Only one Published version per product and language (SDD 3.2.1 i)
create unique index ux_content_versions_published on content_versions (product_id, language) where status = 'published';

-- One card: at most 60 words (NFR-U-01), naming the clauses it summarises (FR-L-06)
create table cards (
    id           uuid primary key default gen_random_uuid(),
    insurer_id   uuid not null references insurers (id),
    version_id   uuid not null references content_versions (id),
    position     int not null check (position > 0),
    type         text not null check (type in (
                     'covered', 'not_covered', 'limit', 'waiting_period', 'excess',
                     'how_to_claim', 'rights', 'general')),
    title        text not null,
    body         text not null check (array_length(regexp_split_to_array(btrim(body), '\s+'), 1) <= 60),
    clause_ref   text,
    is_key_fact  boolean not null default true,          -- optional detail cards don't count for Read % (FR-L-04)
    critical     boolean not null default false,          -- critical key-fact cards carry a check (FR-L-05)
    created_at   timestamptz not null default now(),
    updated_at   timestamptz,
    unique (version_id, position),
    check (not critical or is_key_fact)
);

-- A one-tap comprehension check on a critical card (FR-L-05, SDD 3.2.1 iii)
create table checks (
    id             uuid primary key default gen_random_uuid(),
    insurer_id     uuid not null references insurers (id),
    card_id        uuid not null unique references cards (id),   -- one check per card
    question       text not null,
    options        jsonb not null check (jsonb_typeof(options) = 'array' and jsonb_array_length(options) between 2 and 3),
    correct_index  int not null check (correct_index >= 0),
    explanation    text not null,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz,
    check (correct_index < jsonb_array_length(options))
);

-- Per client and card: viewed, first answer right, last looked (feeds Read and Understood)
create table reading_progress (
    id              uuid primary key default gen_random_uuid(),
    insurer_id      uuid not null references insurers (id),
    client_id       uuid not null references clients (id),
    card_id         uuid not null references cards (id),
    viewed          boolean not null default true,
    correct_first   boolean,                 -- null until the check (if any) is answered
    first_seen_at   timestamptz not null default now(),
    last_seen_at    timestamptz not null default now(),
    unique (client_id, card_id)
);
create index ix_reading_progress_card on reading_progress (card_id);

-- Anonymous reading analytics against a random device ID, never the client (FR-L-09, SRS 3.3 level 1)
create table card_view_events (
    id                uuid primary key default gen_random_uuid(),
    insurer_id        uuid not null references insurers (id),
    device_random_id  text not null,
    card_id           uuid not null references cards (id),
    seconds           int not null check (seconds >= 0),
    check_correct     boolean,
    viewed_at         timestamptz not null default now()
);
create index ix_card_view_events_card on card_view_events (card_id, viewed_at);
