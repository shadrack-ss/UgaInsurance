-- V11: what the card editor and the review screen need (Figma 47, 15, 103; SRS FR-S-04, FR-S-08, FR-L-02..07)

-- The line under the product name in lists, e.g. "Hospital, outpatient, maternity"
alter table products add column summary text;

-- Review: the compliance officer can send a version back with a note, and can approve it to go
-- live at a later date (FR-S-10 "apply from a publish date"); a job publishes it then.
alter table content_versions
    add column review_note    text,
    add column sent_back_by   uuid references staff_users (id),
    add column sent_back_at   timestamptz,
    add column publish_at     timestamptz;
create index ix_content_versions_sent_back_by on content_versions (sent_back_by);

-- At most one version being worked on per product and language: a new draft starts only after
-- the last one is published or retired.
create unique index ux_content_versions_open on content_versions (product_id, language)
    where status in ('draft', 'in_review', 'approved');

-- A card as the editor builds it: a small label above the title (eyebrow), points that each carry
-- a tone (covered, not covered, waiting, limit, note), and a worked example. The API keeps the
-- words of title-free text (body + points + example) at 60 or fewer (NFR-U-01).
alter table cards
    add column eyebrow  text,
    add column points   jsonb not null default '[]'::jsonb
        check (jsonb_typeof(points) = 'array' and jsonb_array_length(points) <= 8),
    add column example  text;

-- Terms found in both a "covered" and a "not covered" card of the same version (FR-S-08).
-- Recomputed when the version is submitted; each must be resolved before it can be published.
create table content_flags (
    id                   uuid primary key default gen_random_uuid(),
    insurer_id           uuid not null references insurers (id),
    version_id           uuid not null references content_versions (id),
    term                 text not null,
    covered_card_id      uuid not null references cards (id),
    not_covered_card_id  uuid not null references cards (id),
    status               text not null default 'open' check (status in ('open', 'resolved')),
    resolution           text check (resolution in ('keep_covered', 'keep_not_covered', 'sent_back')),
    note                 text,
    resolved_by          uuid references staff_users (id),
    resolved_at          timestamptz,
    created_at           timestamptz not null default now(),
    unique (version_id, term),
    check ((status = 'open') = (resolution is null))
);
create index ix_content_flags_insurer on content_flags (insurer_id);
create index ix_content_flags_covered_card_id on content_flags (covered_card_id);
create index ix_content_flags_not_covered_card_id on content_flags (not_covered_card_id);
create index ix_content_flags_resolved_by on content_flags (resolved_by);

-- A version is frozen once it leaves Draft: its cards and checks cannot change (SDD 3.2.1 i),
-- so every confirmation can show exactly what the client saw (NFR-C-01).
create function content_frozen_unless_draft() returns trigger
    language plpgsql as $$
declare
    v_id uuid;
    v_status text;
begin
    if tg_table_name = 'cards' then
        v_id := coalesce(new.version_id, old.version_id);
    else
        select c.version_id into v_id from cards c where c.id = coalesce(new.card_id, old.card_id);
    end if;
    select status into v_status from content_versions where id = v_id;
    if v_status is distinct from 'draft' then
        raise exception 'content version % is % and cannot be edited', v_id, v_status
            using errcode = 'check_violation';
    end if;
    return coalesce(new, old);
end;
$$;

create trigger trg_cards_frozen before insert or update or delete on cards
    for each row execute function content_frozen_unless_draft();
create trigger trg_checks_frozen before insert or update or delete on checks
    for each row execute function content_frozen_unless_draft();

-- A published version can only be retired; a retired one cannot change at all.
create function content_version_published_is_final() returns trigger
    language plpgsql as $$
begin
    if old.status = 'retired' then
        raise exception 'content version % is retired', old.id using errcode = 'check_violation';
    end if;
    if old.status = 'published' and (new.status <> 'retired'
            or new.title is distinct from old.title or new.policy_wording is distinct from old.policy_wording
            or new.three_points is distinct from old.three_points or new.version_no <> old.version_no) then
        raise exception 'content version % is published; edits make a new draft', old.id
            using errcode = 'check_violation';
    end if;
    return new;
end;
$$;

create trigger trg_content_versions_final before update on content_versions
    for each row execute function content_version_published_is_final();

create trigger trg_content_versions_no_delete before delete on content_versions
    for each row when (old.status in ('published', 'retired'))
    execute function forbid_change();
