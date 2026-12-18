-- V7: consent, questions, complaints, data requests, record views, approvals, configuration,
-- notifications and the audit log (SDD 3.1.1, 3.7.2, 5.2.4; SRS FR-A-04, FR-S-06, FR-S-11..14, FR-N-*)

-- One consent given or refused, with the privacy notice version (FR-A-04, FR-A-09)
create table consent (
    id              uuid primary key default gen_random_uuid(),
    insurer_id      uuid not null references insurers (id),
    client_id       uuid not null references clients (id),
    purpose         text not null check (purpose in ('service', 'health', 'analytics', 'marketing')),
    granted         boolean not null,
    notice_version  text not null,
    application_id  uuid references applications (id),   -- health consent is asked again per application
    recorded_at     timestamptz not null default now()
);
create index ix_consent_client on consent (client_id, purpose, recorded_at desc);

-- A client's question about a product or card, and the staff answer (FR-L-14, FR-S-09)
create table question (
    id           uuid primary key default gen_random_uuid(),
    insurer_id   uuid not null references insurers (id),
    client_id    uuid not null references clients (id),
    product_id   uuid not null references products (id),
    card_id      uuid references cards (id),
    body         text not null,
    answer       text,
    answered_by  uuid references staff_users (id),
    clause_ref   text,
    asked_at     timestamptz not null default now(),
    answered_at  timestamptz
);
create index ix_question_open on question (insurer_id, asked_at) where answered_at is null;

-- Complaints with a reply-by date and escalation to the principal officer (FR-S-14)
create table complaint (
    id            uuid primary key default gen_random_uuid(),
    insurer_id    uuid not null references insurers (id),
    client_id     uuid not null references clients (id),
    claim_id      uuid references claims (id),
    body          text not null,
    reply_by      date not null,
    status        text not null default 'open' check (status in ('open', 'answered', 'escalated', 'closed')),
    response      text,
    handled_by    uuid references staff_users (id),
    escalated_to  text,                 -- the principal officer, who may have no account
    escalated_at  timestamptz,
    responded_at  timestamptz,
    created_at    timestamptz not null default now(),
    updated_at    timestamptz
);
create index ix_complaint_queue on complaint (insurer_id, status, reply_by);

-- Copy, correction and deletion requests, handled by the compliance officer (FR-A-05, FR-S-13)
create table data_request (
    id                   uuid primary key default gen_random_uuid(),
    insurer_id           uuid not null references insurers (id),
    client_id            uuid not null references clients (id),
    handled_by           uuid references staff_users (id),
    type                 text not null check (type in ('copy', 'correction', 'deletion')),
    details              text,
    identity_checked_at  timestamptz,
    due_at               date not null,
    status               text not null default 'received' check (status in ('received', 'in_progress', 'completed', 'rejected')),
    letter_body          text,          -- plain-language letter: what was done, kept and why
    letter_sent_at       timestamptz,
    created_at           timestamptz not null default now(),
    updated_at           timestamptz
);
create index ix_data_request_queue on data_request (insurer_id, status, due_at);

-- A staff member opening a client record or a full ID number, with the reason (FR-S-12)
create table record_view (
    id             uuid primary key default gen_random_uuid(),
    insurer_id     uuid not null references insurers (id),
    staff_id       uuid not null references staff_users (id),
    client_id      uuid not null references clients (id),
    reason         text not null,
    full_id_shown  boolean not null default false,
    viewed_at      timestamptz not null default now()
);
create index ix_record_view_client on record_view (client_id, viewed_at);

-- A request that needs a second person; requester and approver must differ (SDD 3.7.5 ii)
create table approval (
    id               uuid primary key default gen_random_uuid(),
    insurer_id       uuid not null references insurers (id),
    entity           text not null,          -- table name, e.g. 'applications', 'claims'
    entity_id        uuid not null,
    action           text not null check (action in (
                         'application_decline', 'claim_decline', 'claim_approve_above_limit',
                         'policy_cancel', 'refund', 'role_change', 'limit_change',
                         'staff_permission_grant', 'staff_permission_withdraw', 'config_publish')),
    amount_ugx       bigint,                 -- for limit checks
    requested_by     uuid not null references staff_users (id),
    request_reason   text not null,
    status           text not null default 'pending' check (status in ('pending', 'approved', 'rejected')),
    approved_by      uuid references staff_users (id),
    decision_reason  text,
    requested_at     timestamptz not null default now(),
    decided_at       timestamptz,
    check (approved_by is null or approved_by <> requested_by),
    check ((status = 'pending') = (approved_by is null))
);
create index ix_approval_pending on approval (insurer_id, status, requested_at);
-- One open request per record and action
create unique index ux_approval_open on approval (entity, entity_id, action) where status = 'pending';

alter table staff_permission
    add constraint fk_staff_permission_approval foreign key (approval_id) references approval (id);

-- A published change to the insurer's configuration (FR-S-10): versioned, approved, effective from a date
create table config_version (
    id           uuid primary key default gen_random_uuid(),
    insurer_id   uuid not null references insurers (id),
    kind         text not null,              -- e.g. 'product_rules', 'proposal_fields', 'messages', 'branding'
    entity_id    uuid,
    version      int not null check (version > 0),
    payload      jsonb not null,
    status       text not null default 'draft' check (status in ('draft', 'pending_approval', 'approved', 'published')),
    approval_id  uuid references approval (id),
    active_from  timestamptz,
    created_by   uuid not null references staff_users (id),
    created_at   timestamptz not null default now(),
    unique (insurer_id, kind, entity_id, version)
);

-- Messages sent to clients. No ID numbers, health details or full policy numbers (FR-N-04).
-- A failed SMS is retried twice within 1 hour, then shown in the app (NFR-R-03).
create table notifications (
    id                   uuid primary key default gen_random_uuid(),
    insurer_id           uuid not null references insurers (id),
    client_id            uuid not null references clients (id),
    channel              text not null check (channel in ('sms', 'push', 'in_app')),
    template             text not null,
    body                 text not null,
    status               text not null default 'queued' check (status in ('queued', 'sent', 'delivered', 'failed')),
    provider_message_id  text,
    attempts             int not null default 0 check (attempts between 0 and 3),
    last_attempt_at      timestamptz,
    show_in_app          boolean not null default false,
    read_at              timestamptz,
    created_at           timestamptz not null default now(),
    sent_at              timestamptz,
    delivered_at         timestamptz
);
create index ix_notifications_client on notifications (client_id, created_at desc);
create index ix_notifications_retry on notifications (status, last_attempt_at) where status = 'failed';

-- Append-only audit log of every staff and system action on client data.
-- Each row stores the hash of the previous row, so a later change breaks the chain (SDD 5.2.4).
create table audit_events (
    id          uuid primary key default gen_random_uuid(),
    insurer_id  uuid not null references insurers (id),
    seq         bigint generated always as identity unique,   -- order for the hash chain
    actor_type  text not null check (actor_type in ('client', 'staff', 'system')),
    actor_id    uuid,
    role        text,
    action      text not null,
    entity      text not null,
    entity_id   uuid,
    device      text,
    details     jsonb,
    at          timestamptz not null default now(),
    prev_hash   text,
    hash        text not null
);
create index ix_audit_events_entity on audit_events (insurer_id, entity, entity_id);
create index ix_audit_events_actor on audit_events (insurer_id, actor_id, at);

-- Refuse updates and deletes on append-only tables, whoever the database user is
create function forbid_change() returns trigger language plpgsql as $$
begin
    raise exception '% is append-only', tg_table_name;
end;
$$;

create trigger audit_events_append_only before update or delete on audit_events
    for each row execute function forbid_change();
create trigger claim_events_append_only before update or delete on claim_events
    for each row execute function forbid_change();
