-- (v2) -- Demo data for the supervisor walk-through (Day 10). Development only, like the other R__dev_seed files.
-- It gives the staff screens something to show on a fresh database: three clients with policies in different states,
-- a claim being assessed, a failed payment and some money that matched nothing. Everything here is invented.
--
-- These clients have no PIN, so they cannot sign in on the phone: the PIN is hashed with a secret kept outside the
-- database and only the app can make one. To show the phone side, register a new number in the app (see DEMO.md).
-- Repeatable and safe to re-run: each client is added only if the phone is not there yet.

do $$
declare
    ins uuid := (select id from insurers where code = 'demo');
    uw  uuid := (select id from staff_users where email = 'underwriter@demo.ugainsurance.test');
    rec record;
    inst bigint; c uuid; app uuid; q uuid; conf uuid; pol uuid; ver uuid; prod uuid; pay uuid;
begin
    if ins is null or uw is null then
        return;
    end if;
    for rec in
        select * from (values
            ('+256772000101', 'Amina',  'Nakato',   'funeral',           60000::bigint,   3000000::bigint, 'active',       null::date),
            ('+256752000102', 'Brian',  'Okello',   'personal-accident', 18000::bigint,   5000000::bigint, 'grace_period', current_date + 10),
            ('+256772000103', 'Cathy',  'Namukasa', 'motor-tp',          350000::bigint, 20000000::bigint, 'paused',       null::date)
        ) as t(phone, first_name, surname, product, premium, sum_insured, pstatus, grace_until)
    loop
        inst := round(rec.premium * 1.05 / 12);
        continue when exists (select 1 from clients where insurer_id = ins and phone = rec.phone);
        select id into prod from products where insurer_id = ins and code = rec.product;
        continue when prod is null;
        select id into ver from content_versions where product_id = prod and status = 'published' and language = 'en' limit 1;
        continue when ver is null;

        insert into clients (insurer_id, phone, first_name, surname, pin_hash, status)
        values (ins, rec.phone, rec.first_name, rec.surname, 'demo-no-pin', 'active') returning id into c;
        insert into applications (insurer_id, client_id, product_id, status) values (ins, c, prod, 'signed') returning id into app;
        insert into quotes (insurer_id, application_id, issued_by, premium_ugx, insured_summary, terms, sum_insured_ugx, excess_ugx,
                            frequency_options, cover_start, valid_until, status)
        values (ins, app, uw, rec.premium, 'Demo cover for ' || rec.first_name, '{}'::jsonb, rec.sum_insured, 0,
                jsonb_build_array(
                    jsonb_build_object('frequency', 'yearly', 'payments', 1, 'total_ugx', rec.premium, 'instalment_ugx', rec.premium),
                    jsonb_build_object('frequency', 'monthly', 'payments', 12, 'total_ugx', inst * 12, 'instalment_ugx', inst)), current_date - 60, current_date + 14, 'signed') returning id into q;
        insert into confirmations (insurer_id, quote_id, version_id, confirmed_by, frequency)
        values (ins, q, ver, c, 'monthly') returning id into conf;
        insert into policies (insurer_id, confirmation_id, client_id, product_id, content_version_id, number, start_date, end_date,
                              frequency, status, activated_at, grace_until, paused_at)
        values (ins, conf, c, prod, ver, 'DEMO-' || substr(rec.phone, 11), current_date - 60, current_date + 305, 'monthly',
                rec.pstatus, now() - interval '60 days', rec.grace_until,
                case when rec.pstatus = 'paused' then now() - interval '5 days' end) returning id into pol;

        -- Two instalments paid, and for the policy in grace one that failed
        insert into payments (insurer_id, policy_id, client_id, payer_phone, amount_ugx, provider, reference, status, paid_at)
        values (ins, pol, c, rec.phone, inst, case when rec.phone like '+25675%' then 'airtel' else 'mtn' end,
                'DEMO' || substr(rec.phone, 11) || 'A', 'successful', now() - interval '50 days');
        if rec.pstatus = 'grace_period' then
            insert into payments (insurer_id, policy_id, client_id, payer_phone, amount_ugx, provider, reference, status)
            values (ins, pol, c, rec.phone, inst, 'airtel', 'DEMO' || substr(rec.phone, 11) || 'F', 'failed');
        end if;

        -- Amina has a claim being assessed
        if rec.product = 'funeral' then
            insert into claims (insurer_id, policy_id, client_id, claim_no, client_draft_id, type, incident_at, description, deadline, status)
            values (ins, pol, c, 'CLM-DEMO-001', 'demo-draft-001', 'death_of_insured', now() - interval '6 days',
                    'My father died at home. The burial was held in Wakiso.', current_date + 24, 'under_assessment');
        end if;
    end loop;

    -- Money from a provider callback that matched no payment: Finance matches it or marks it to be paid back
    insert into unmatched_payment (insurer_id, provider, reference, provider_reference, amount_ugx, payer_phone, status)
    select ins, 'mtn', 'DEMOSTRAY1', 'MP-DEMOSTRAY1', 5250, '+256772000999', 'open'
    where not exists (select 1 from unmatched_payment where reference = 'DEMOSTRAY1');
end $$;
