-- SDD v1.5 section 3.11 / SRS v1.5 FR-P-14: typed actor and sender references,
-- the client on a policy tied to its confirmation, and beneficiaries.

-- 1. Claim events: the actor is a real client or staff row, or nobody for a system event.
--    (Row triggers on claim_events block UPDATE/DELETE only; ALTER TABLE is unaffected.)
alter table claim_events drop column actor_id;
alter table claim_events
    add column actor_client_id uuid references clients (id),
    add column actor_staff_id  uuid references staff_users (id),
    add constraint ck_claim_events_actor check (
        (actor_type = 'client' and actor_client_id is not null and actor_staff_id is null)
     or (actor_type = 'staff'  and actor_staff_id  is not null and actor_client_id is null)
     or (actor_type = 'system' and actor_client_id is null     and actor_staff_id is null));
create index ix_claim_events_actor_client_id on claim_events (actor_client_id);
create index ix_claim_events_actor_staff_id on claim_events (actor_staff_id);

-- 2. Claim messages: the sender is the client or a staff member, never both.
alter table messages drop column sender_id;
alter table messages
    add column sender_client_id uuid references clients (id),
    add column sender_staff_id  uuid references staff_users (id),
    add constraint ck_messages_sender check (
        (sender_type = 'client' and sender_client_id is not null and sender_staff_id is null)
     or (sender_type = 'staff'  and sender_staff_id  is not null and sender_client_id is null));
create index ix_messages_sender_client_id on messages (sender_client_id);
create index ix_messages_sender_staff_id on messages (sender_staff_id);

-- 3. A policy's client must be the client who confirmed the quote.
alter table confirmations add constraint uq_confirmations_id_client unique (id, confirmed_by);
alter table policies
    add constraint fk_policies_confirmation_client
    foreign key (confirmation_id, client_id) references confirmations (id, confirmed_by);

-- 4. Beneficiaries named on an application (FR-P-14). Shares of one application total 100;
--    the API checks the total when the list is replaced (PUT replaces the whole list).
--    Once the application is signed the rows are frozen, like the quote.
create table beneficiaries (
    id             uuid primary key default gen_random_uuid(),
    insurer_id     uuid not null references insurers (id),
    application_id uuid not null references applications (id),
    first_name     text not null,
    middle_name    text,
    surname        text not null,
    relationship   text not null,
    phone          text,
    share_percent  int  not null check (share_percent between 1 and 100),
    created_at     timestamptz not null default now(),
    updated_at     timestamptz
);
create index ix_beneficiaries_application_id on beneficiaries (application_id);
create index ix_beneficiaries_insurer on beneficiaries (insurer_id);

create function beneficiaries_frozen_after_signing() returns trigger
    language plpgsql as $$
declare
    app_id uuid := coalesce(new.application_id, old.application_id);
    app_status text;
begin
    select status into app_status from applications where id = app_id;
    if app_status in ('signed', 'active') then
        raise exception 'beneficiaries of application % are frozen after signing', app_id
            using errcode = 'check_violation';
    end if;
    return coalesce(new, old);
end;
$$;

create trigger trg_beneficiaries_frozen
    before insert or update or delete on beneficiaries
    for each row execute function beneficiaries_frozen_after_signing();
