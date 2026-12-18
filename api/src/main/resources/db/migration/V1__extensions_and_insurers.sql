-- V1: extensions and the insurer every other row belongs to (SDD 1.4, 5.2.5; SRS 2.2.2)

create extension if not exists postgis;

-- One licensed insurer using the platform. Every other table carries insurer_id.
create table insurers (
    id               uuid primary key default gen_random_uuid(),
    code             text not null unique,
    name             text not null,
    logo_url         text,
    colours          jsonb not null default '{}'::jsonb,
    sms_sender_name  text,
    -- Modules switched on per insurer (SDD 6.3), e.g. {"learn": true, "apply": true, "claim": false}
    enabled_modules  jsonb not null default '{"learn": true, "apply": true, "claim": true}'::jsonb,
    -- Retention periods, stage target times, branch list, merchant accounts (SRS 2.2.2)
    settings         jsonb not null default '{}'::jsonb,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz
);
