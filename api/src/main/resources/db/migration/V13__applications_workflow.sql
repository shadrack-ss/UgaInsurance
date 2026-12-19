-- V13: what Day 5 needs on top of V4 and V10 (SDD 3.2.2, 3.1.1; SRS FR-P-01 to FR-P-14, FR-S-18)

-- 1. Who receives the payout: required on life and funeral cover, offered on personal accident
--    where the insurer chooses (FR-P-14).
alter table products
    add column beneficiaries text not null default 'none' check (beneficiaries in ('none', 'offered', 'required'));

-- 2. Proposal fields: a National ID field (stored encrypted on the client, never in the answers)
--    and a line of help under a field.
alter table proposal_fields drop constraint proposal_fields_field_type_check;
alter table proposal_fields add constraint proposal_fields_field_type_check check (field_type in (
    'text', 'number', 'date', 'select', 'boolean', 'photo', 'document', 'national_id'));
alter table proposal_fields add column help text;

-- 3. Applications: a number people can read out (APP-1001), health content (FR-S-18), the
--    proposed decline awaiting a second underwriter (FR-P-13), the client's reply to a request
--    for information (FR-P-12) and the declaration at submit (FR-P-03).
create sequence application_number_seq start 1001;
alter table applications
    add column number               text,
    add column has_health           boolean not null default false,
    add column decline_proposed_by  uuid references staff_users (id),
    add column decline_approval_id  uuid references approval (id),
    add column info_reply_note      text,
    add column info_replied_at      timestamptz,
    add column declared_at          timestamptz,
    add column decided_at           timestamptz;
update applications set number = 'APP-' || nextval('application_number_seq') where number is null;
alter table applications
    alter column number set not null,
    alter column number set default ('APP-' || nextval('application_number_seq'));
create unique index ux_applications_number on applications (insurer_id, number);
create index ix_applications_decline_proposed_by on applications (decline_proposed_by);
create index ix_applications_decline_approval on applications (decline_approval_id);
-- One open application per client and product
create unique index ux_applications_open on applications (client_id, product_id) where status in (
    'draft', 'submitted', 'info_requested', 'visit_booked', 'decline_awaiting_approval', 'quoted', 'confirmed', 'signed');

-- 4. A medical document is health data (FR-S-18), whatever field it answers.
alter table application_documents
    add column is_health boolean not null default false;

-- 5. Every move of an application, kept for good (SDD 3.2: "every move writes an event").
create table application_events (
    id               uuid primary key default gen_random_uuid(),
    insurer_id       uuid not null references insurers (id),
    application_id   uuid not null references applications (id),
    from_status      text,
    to_status        text not null,
    actor_type       text not null check (actor_type in ('client', 'staff', 'system')),
    actor_client_id  uuid references clients (id),
    actor_staff_id   uuid references staff_users (id),
    note             text,
    at               timestamptz not null default now(),
    constraint ck_application_events_actor check (
        (actor_type = 'client' and actor_client_id is not null and actor_staff_id is null)
     or (actor_type = 'staff'  and actor_staff_id  is not null and actor_client_id is null)
     or (actor_type = 'system' and actor_client_id is null     and actor_staff_id is null))
);
create index ix_application_events_application on application_events (application_id, at);
create index ix_application_events_actor_client on application_events (actor_client_id);
create index ix_application_events_actor_staff on application_events (actor_staff_id);
create index ix_application_events_insurer on application_events (insurer_id);
create trigger trg_application_events_insert_only before update or delete on application_events
    for each row execute function forbid_change();

-- 6. A quote is the offer: once issued its figures never change; a change is a new quote
--    (FR-P-06). Only the status and links may move.
create function quote_terms_are_final() returns trigger
    language plpgsql as $$
begin
    if (new.premium_ugx, new.insured_summary, new.terms, new.sum_insured_ugx, new.excess_ugx,
        new.frequency_options, new.cover_start, new.valid_until, new.issued_by, new.application_id)
       is distinct from
       (old.premium_ugx, old.insured_summary, old.terms, old.sum_insured_ugx, old.excess_ugx,
        old.frequency_options, old.cover_start, old.valid_until, old.issued_by, old.application_id) then
        raise exception 'quote % cannot be changed; issue a new quote', old.id using errcode = 'check_violation';
    end if;
    return new;
end;
$$;
create trigger trg_quotes_final before update on quotes
    for each row execute function quote_terms_are_final();
create trigger trg_quotes_no_delete before delete on quotes
    for each row execute function forbid_change();
