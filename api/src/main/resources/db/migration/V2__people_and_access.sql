-- V2: staff, roles, clients and client sign-in (SDD 3.1.1, 5.2.1, 5.2.2; SRS FR-A-01..09, FR-S-11)

-- What each role may do, with a starting approval limit and a ceiling (SDD 3.7.5 v)
create table role_permission (
    id                 uuid primary key default gen_random_uuid(),
    insurer_id         uuid not null references insurers (id),
    role               text not null check (role in (
                           'underwriter', 'claims_officer', 'claims_manager', 'content_editor',
                           'compliance_officer', 'finance_officer', 'administrator')),
    permission         text not null,
    default_limit_ugx  bigint not null default 0 check (default_limit_ugx >= 0),
    ceiling_ugx        bigint not null default 0,
    created_at         timestamptz not null default now(),
    updated_at         timestamptz,
    unique (insurer_id, role, permission),
    check (default_limit_ugx <= ceiling_ugx)
);

-- Insurer staff. They sign in through the OIDC provider; no password is stored (FR-A-07).
create table staff_users (
    id                  uuid primary key default gen_random_uuid(),
    insurer_id          uuid not null references insurers (id),
    role                text not null check (role in (
                            'underwriter', 'claims_officer', 'claims_manager', 'content_editor',
                            'compliance_officer', 'finance_officer', 'administrator')),
    first_name          text not null,
    middle_name         text,
    surname             text not null,
    email               text not null,
    idp_subject         text unique,             -- the identity provider's user ID; set on first sign-in
    approval_limit_ugx  bigint not null default 0 check (approval_limit_ugx >= 0),
    invited_at          timestamptz,
    invite_expires_at   timestamptz,              -- 72 hours after the invite (FR-S-11)
    removed_at          timestamptz,              -- removed staff are refused at sign-in
    created_at          timestamptz not null default now(),
    updated_at          timestamptz,
    unique (insurer_id, email)
);

-- A permission given to one person, such as seeing health answers (SDD 5.2.2).
-- Granting or withdrawing goes through approval (FK added in V7).
create table staff_permission (
    id            uuid primary key default gen_random_uuid(),
    insurer_id    uuid not null references insurers (id),
    staff_id      uuid not null references staff_users (id),
    permission    text not null check (permission in ('health_data')),
    granted_by    uuid not null references staff_users (id),
    granted_at    timestamptz not null default now(),
    withdrawn_by  uuid references staff_users (id),
    withdrawn_at  timestamptz,
    approval_id   uuid,
    check (staff_id <> granted_by)
);
create index ix_staff_permission_staff on staff_permission (staff_id);
-- One active grant per person and permission
create unique index ux_staff_permission_active on staff_permission (staff_id, permission) where withdrawn_at is null;

-- Prospective clients and policyholders. The phone number is the login (FR-A-01, FR-A-03).
create table clients (
    id                    uuid primary key default gen_random_uuid(),
    insurer_id            uuid not null references insurers (id),
    phone                 text not null check (phone ~ '^\+256[0-9]{9}$'),
    first_name            text,
    middle_name           text,
    surname               text,
    language              text not null default 'en' check (language in ('en', 'lg', 'nyn', 'sw')),
    pin_hash              text,                   -- Argon2id with a server-side pepper; never the PIN
    pin_failed_attempts   int not null default 0,
    locked_until          timestamptz,
    national_id_enc       bytea,                  -- AES-256-GCM in the API; only when the product needs it
    status                text not null default 'pending' check (status in ('pending', 'active', 'locked', 'closed')),
    created_at            timestamptz not null default now(),
    updated_at            timestamptz,
    unique (insurer_id, phone),
    -- Names and PIN are required once registration is finished
    check (status = 'pending' or (first_name is not null and surname is not null and pin_hash is not null))
);

-- Devices a client has signed in on; a new device needs SMS code and PIN (SDD 5.2.1 ii)
create table client_devices (
    id             uuid primary key default gen_random_uuid(),
    insurer_id     uuid not null references insurers (id),
    client_id      uuid not null references clients (id),
    device_id      text not null,
    platform       text,
    trusted        boolean not null default false,
    first_seen_at  timestamptz not null default now(),
    last_seen_at   timestamptz,
    unique (client_id, device_id)
);

-- 30-day refresh tokens, replaced on every use and revoked on logout (SDD 5.2.1 iii)
create table refresh_tokens (
    id           uuid primary key default gen_random_uuid(),
    insurer_id   uuid not null references insurers (id),
    client_id    uuid not null references clients (id),
    device_id    text not null,
    token_hash   text not null unique,
    expires_at   timestamptz not null,
    replaced_by  uuid references refresh_tokens (id),
    revoked_at   timestamptz,
    created_at   timestamptz not null default now()
);
create index ix_refresh_tokens_client on refresh_tokens (client_id);

-- One-time SMS codes: 6 digits, 5 minutes, at most 5 tries, 3 resends an hour (SDD 5.2.1 i)
create table otp_codes (
    id           uuid primary key default gen_random_uuid(),
    insurer_id   uuid not null references insurers (id),
    phone        text not null,
    purpose      text not null check (purpose in ('register', 'new_device', 'reset_pin')),
    code_hash    text not null,
    expires_at   timestamptz not null,
    attempts     int not null default 0 check (attempts between 0 and 5),
    consumed_at  timestamptz,
    created_at   timestamptz not null default now()
);
-- For "3 resends an hour" and finding the latest code
create index ix_otp_codes_phone on otp_codes (insurer_id, phone, created_at desc);
