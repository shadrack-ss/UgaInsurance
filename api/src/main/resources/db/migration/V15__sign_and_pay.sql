-- V15: signing and paying (Day 6; SDD 3.2.2, 3.2.3; SRS FR-P-05 to FR-P-07, FR-P-10, FR-M-01 to FR-M-04)

-- 1. Policy and receipt numbers people can read out on the phone: POL-2026-1001, RCT-100001
create sequence policy_number_seq start 1001;
create sequence receipt_number_seq start 100001;

-- 2. A signing code is bound to the exact summary it signs: a hash of the quote, the chosen
--    frequency, the content version and the beneficiaries. If any of them changes, the code
--    no longer works (FR-P-07).
alter table signing_record add column summary_hash text not null default 'none';
alter table signing_record alter column summary_hash drop default;

-- 3. At most one payment waiting on the provider per policy, so a double tap cannot charge twice
create unique index ux_payments_open_per_policy on payments (policy_id) where status in ('initiated', 'pending');

-- 4. When the provider's signed callback arrived (EIR-02)
alter table payments add column callback_at timestamptz;

-- 5. A signed policy keeps its terms: number, client, product, version and frequency never change
create function policy_terms_are_final() returns trigger
    language plpgsql as $$
begin
    if (new.number, new.client_id, new.product_id, new.content_version_id, new.confirmation_id, new.frequency)
       is distinct from
       (old.number, old.client_id, old.product_id, old.content_version_id, old.confirmation_id, old.frequency) then
        raise exception 'policy % terms cannot be changed', old.id using errcode = 'check_violation';
    end if;
    return new;
end;
$$;
create trigger trg_policies_final before update on policies
    for each row execute function policy_terms_are_final();

-- 6. Signing evidence is never deleted
create trigger trg_signing_record_no_delete before delete on signing_record
    for each row execute function forbid_change();
