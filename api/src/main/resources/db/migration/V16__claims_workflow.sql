-- V16: claims workflow (Day 7; SDD 3.2.4; SRS FR-C-01 to FR-C-07, FR-C-10, FR-C-11, FR-C-14, FR-S-18)

-- 1. Claim numbers people can read out on the phone: CLM-2026-5001
create sequence claim_number_seq start 5001;

-- 2. What the workflow needs to remember on a claim
alter table claims
    add column has_health          boolean not null default false,  -- illness, injury or treatment details (FR-S-18)
    add column outside_cover       boolean not null default false,  -- incident outside the policy's cover dates; flagged, never auto-declined
    add column assessed_loss_ugx   bigint check (assessed_loss_ugx >= 0),
    add column pending_loss_ugx    bigint check (pending_loss_ugx >= 0),   -- an approval above the officer's limit is waiting
    add column pending_excess_ugx  bigint check (pending_excess_ugx >= 0),
    add column payout_approval_id  uuid,
    add column decline_proposed_by uuid references staff_users (id),
    add column decline_approval_id uuid,
    add column docs_requested_at   timestamptz,
    add column docs_reply_note     text,
    add column docs_replied_at     timestamptz,
    add column paid_reference      text;
create index ix_claims_decline_proposed_by on claims (decline_proposed_by) where decline_proposed_by is not null;

-- 3. Documents: which checklist line they answer, whether they are health data, who added them
alter table claim_documents
    add column is_health        boolean not null default false,
    add column requirement_key  text,
    add column uploaded_by_staff uuid references staff_users (id);
create index ix_claim_documents_uploaded_by_staff on claim_documents (uploaded_by_staff) where uploaded_by_staff is not null;
alter table claim_documents drop constraint claim_documents_kind_check;
alter table claim_documents add constraint claim_documents_kind_check check (kind in (
    'damage_photo', 'police_report', 'medical_report', 'invoice', 'driving_permit', 'adjuster_report',
    'death_certificate', 'burial_permit', 'id_copy', 'document', 'other'));

-- 4. A message is never empty and never huge
alter table messages add constraint ck_messages_body_length check (length(body) between 1 and 2000);
