-- Development and test data only. Loaded when the "dev" profile is active (application-dev.yml);
-- never in staging or production. Repeatable: Flyway re-runs it when this file changes.

insert into insurers (code, name, sms_sender_name, colours)
values ('demo', 'Demo Insurance Uganda', 'DemoIns', '{"primary": "#0B5FFF"}')
on conflict (code) do nothing;

-- Staff sign in through the local Keycloak realm (infra/keycloak). The domain check (FR-S-19)
-- uses the demo domain; the realm adds a matching "hd" claim like Google Workspace would.
-- requireSecondFactor is off here only so the demo logins need no authenticator app; a real
-- insurer leaves it on (NFR-S-05), or enforces 2-step verification in Google Workspace.
update insurers
set settings = settings || jsonb_build_object(
        'staffSignIn', jsonb_build_object(
            'provider', 'oidc',
            'domain', 'demo.ugainsurance.test',
            'issuer', 'http://localhost:8180/realms/ugainsurance',
            'audience', 'ugainsurance-api',
            'clientId', 'ugainsurance-dashboard',
            'requireSecondFactor', false),
        'privacyNoticeVersion', '1.0')
where code = 'demo';

-- The ten Keycloak demo users, linked by their fixed Keycloak user IDs (idp_subject).
-- Approval limits are placeholders until the supervisors confirm them.
insert into staff_users (insurer_id, idp_subject, role, first_name, surname, email, approval_limit_ugx)
select i.id, s.idp_subject, s.role, s.first_name, s.surname, s.email, s.limit_ugx
from insurers i
cross join (values
    ('16c67d45-67ab-5ef7-b56e-30414f04ecaf', 'underwriter', 'Grace', 'Namuli', 'underwriter@demo.ugainsurance.test', 5000000),
    ('637efb98-e807-57f6-ab10-cdbdfadae35d', 'claims_officer', 'Peter', 'Okello', 'claims.officer@demo.ugainsurance.test', 2000000),
    ('60510aca-b30a-537a-b055-f32dc75b1a2a', 'claims_manager', 'Sarah', 'Atim', 'claims.manager@demo.ugainsurance.test', 20000000),
    ('166b1a5b-e98e-5725-813c-44a6c366d3aa', 'content_editor', 'Brian', 'Mugisha', 'content.editor@demo.ugainsurance.test', 0),
    ('0f2db0e3-3d0e-5a0b-b0df-58903f0b8233', 'compliance_officer', 'Ruth', 'Nakato', 'compliance.officer@demo.ugainsurance.test', 0),
    ('c0b7599a-5436-5f71-a331-2ee5645a36d1', 'finance_officer', 'Isaac', 'Ssempala', 'finance.officer@demo.ugainsurance.test', 0),
    ('8bcfd045-31fd-5f75-984b-5b65bba30fd3', 'administrator', 'Joan', 'Akello', 'administrator@demo.ugainsurance.test', 0),
    ('9fcb0525-60e9-5d86-b24a-ec2f09a1ced3', 'underwriter', 'Moses', 'Kato', 'underwriter2@demo.ugainsurance.test', 5000000),
    ('6e2cb01c-cecb-54a2-92d7-b7708e9a2ba8', 'claims_officer', 'Esther', 'Auma', 'claims.officer2@demo.ugainsurance.test', 2000000),
    ('7e86047c-7869-5cf6-9150-86ed41946817', 'administrator', 'David', 'Opio', 'administrator2@demo.ugainsurance.test', 0)
) as s (idp_subject, role, first_name, surname, email, limit_ugx)
where i.code = 'demo'
on conflict (idp_subject) do update
    set role = excluded.role, first_name = excluded.first_name, surname = excluded.surname,
        email = excluded.email, approval_limit_ugx = excluded.approval_limit_ugx;

-- Health answers: the first underwriter and claims officer hold the permission; underwriter2 and
-- claims.officer2 do not, to show the hidden view (Figma 34b, 73b).
insert into staff_permission (insurer_id, staff_id, permission, granted_by)
select s.insurer_id, s.id, 'health_data', a.id
from staff_users s
join staff_users a on a.insurer_id = s.insurer_id and a.email = 'administrator@demo.ugainsurance.test'
where s.email in ('underwriter@demo.ugainsurance.test', 'claims.officer@demo.ugainsurance.test')
on conflict do nothing;

-- Products. Motor Third Party has a published version 1 written by the content editor and
-- approved by the compliance officer. The wording is demo text, not a real insurer's policy.
insert into products (insurer_id, code, name, summary, category, business_class, claim_notice_days, payment_frequencies)
select i.id, p.code, p.name, p.summary, p.category, p.business_class, 30, p.freq::jsonb
from insurers i
cross join (values
    ('motor-tp', 'Motor Third Party', 'Cover the law requires for any vehicle', 'motor', 'general',
     '[{"frequency": "yearly", "enabled": true}]'),
    ('personal-accident', 'Personal Accident', 'Injury and death from accidents', 'personal_accident', 'general',
     '[{"frequency": "quarterly", "enabled": true}, {"frequency": "yearly", "enabled": true}]')
) as p (code, name, summary, category, business_class, freq)
where i.code = 'demo'
on conflict (insurer_id, code) do nothing;

do $$
declare
    ins uuid;
    prod uuid;
    editor uuid;
    approver uuid;
    v uuid;
    c uuid;
begin
    select id into ins from insurers where code = 'demo';
    select id into prod from products where insurer_id = ins and code = 'motor-tp';
    if exists (select 1 from content_versions where product_id = prod) then
        return;
    end if;
    select id into editor from staff_users where email = 'content.editor@demo.ugainsurance.test';
    select id into approver from staff_users where email = 'compliance.officer@demo.ugainsurance.test';

    insert into content_versions (insurer_id, product_id, language, version_no, title, policy_wording, three_points,
                                  status, created_by)
    values (ins, prod, 'en', 1, 'Motor Third Party',
            'Demo wording for development only. Replace it with the insurer''s approved policy wording.',
            '["It pays other people you injure, not your own vehicle", "Tell the police within 24 hours", "Claim within 30 days"]',
            'draft', editor)
    returning id into v;

    insert into cards (insurer_id, version_id, position, type, eyebrow, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 1, 'general', 'MOTOR THIRD PARTY', 'What this cover is',
            'The cover the law requires for every vehicle on a Ugandan road. It pays other people hurt in an accident you cause.',
            '[]', null, true, false);

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 2, 'covered', 'What is covered', '',
            '[{"tone": "covered", "label": "Medical cost cover", "text": "Treatment costs of people your vehicle hurts"},
              {"tone": "covered", "label": "Death compensation", "text": "Paid to the family of a person your vehicle kills"},
              {"tone": "covered", "label": "Passenger cover", "text": "People riding with you, except the driver"}]',
            'Section 1', true, true)
    returning id into c;
    insert into checks (insurer_id, card_id, question, options, correct_index, explanation)
    values (ins, c, 'A pedestrian is hurt by your car. Does this policy pay for their treatment?', '["Yes", "No"]', 0,
            'Injury to other people is exactly what third party cover is for.');

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 3, 'not_covered', 'What is not covered', '',
            '[{"tone": "not_covered", "label": "Your own vehicle", "text": "Repairs, fire or theft of your car"},
              {"tone": "not_covered", "label": "Your own injuries", "text": "Treatment for you as the driver"},
              {"tone": "not_covered", "label": "Driving without a permit", "text": "Accidents while the driver has no valid permit"}]',
            'Section 2', true, true)
    returning id into c;
    insert into checks (insurer_id, card_id, question, options, correct_index, explanation)
    values (ins, c, 'Your own car is damaged in a crash you caused. Does this policy pay for the repairs?', '["Yes", "No"]', 1,
            'Third party cover pays other people, not your own vehicle. Comprehensive cover pays for your car.');

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 4, 'limit', 'The most it pays', 'The limits come from the Motor Vehicle Insurance (Third Party Risks) Act.',
            '[{"tone": "limit", "label": "Each accident", "text": "Up to the amount on your certificate"}]',
            'Section 3', true, false);

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 5, 'waiting_period', 'When cover starts',
            'There is no waiting period. Cover starts on the date on your certificate, once your payment is confirmed.',
            '[]', 'Section 4', true, false);

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 6, 'excess', 'What you pay yourself on a claim',
            'Some covers make you pay the first part of each claim yourself. This is called the excess. This cover has none: the injured person is paid in full, up to the limits.',
            '[]', 'Section 5', true, false);

    insert into cards (insurer_id, version_id, position, type, title, body, points, example, clause_ref, is_key_fact, critical)
    values (ins, v, 7, 'how_to_claim', 'How and when to claim',
            'Report the accident to the police within 24 hours and to the insurer within 30 days. Keep the police report.',
            '[]', 'Example: an accident on 1 March must reach the police by 2 March and the insurer by 31 March.',
            'Section 6', true, true)
    returning id into c;
    insert into checks (insurer_id, card_id, question, options, correct_index, explanation)
    values (ins, c, 'How soon must you tell the police about an accident?', '["Within 24 hours", "Within 30 days", "Only if someone dies"]', 0,
            'The police must hear about it within 24 hours; you then have 30 days to tell the insurer.');

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 8, 'rights', 'If you disagree',
            'Ask the insurer to review the decision first. You can then complain to the Insurance Regulatory Authority (IRA) and appeal to the Insurance Appeals Tribunal.',
            '[]', null, true, false);

    update content_versions
    set status = 'in_review', submitted_by = editor, submitted_at = now() - interval '2 days'
    where id = v;
    update content_versions
    set status = 'published', approved_by = approver, approved_at = now() - interval '1 day', published_at = now() - interval '1 day'
    where id = v;
end;
$$;

-- Personal Accident: published version 1 with an optional detail card (it does not count for
-- Read %, FR-L-04). Demo text and figures, not a real insurer's policy.
do $$
declare
    ins uuid;
    prod uuid;
    editor uuid;
    approver uuid;
    v uuid;
    c uuid;
begin
    select id into ins from insurers where code = 'demo';
    select id into prod from products where insurer_id = ins and code = 'personal-accident';
    if exists (select 1 from content_versions where product_id = prod) then
        return;
    end if;
    select id into editor from staff_users where email = 'content.editor@demo.ugainsurance.test';
    select id into approver from staff_users where email = 'compliance.officer@demo.ugainsurance.test';

    insert into content_versions (insurer_id, product_id, language, version_no, title, policy_wording, three_points,
                                  status, created_by)
    values (ins, prod, 'en', 1, 'Personal Accident Cover',
            'Demo wording for development only. Replace it with the insurer''s approved policy wording.',
            '["Accidents are covered from the day your cover starts", "Illness is not covered: this is accident cover only", "You pay the first UGX 50,000 of medical bills"]',
            'draft', editor)
    returning id into v;

    insert into cards (insurer_id, version_id, position, type, eyebrow, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 1, 'general', 'PERSONAL ACCIDENT', 'What this cover is',
            'Money for you or your family if an accident injures you, stops you working, or takes your life.',
            '[]', null, true, false);

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 2, 'covered', 'What is covered', '',
            '[{"tone": "covered", "label": "Medical bills cover", "text": "Treatment after an accident, up to UGX 2,000,000"},
              {"tone": "covered", "label": "Weekly income cover", "text": "UGX 100,000 a week for up to 26 weeks when you cannot work"},
              {"tone": "covered", "label": "Accidental death benefit", "text": "UGX 10,000,000 to the person you name"}]',
            'Section 1', true, true)
    returning id into c;
    insert into checks (insurer_id, card_id, question, options, correct_index, explanation)
    values (ins, c, 'You break your arm falling off a boda boda. Does this cover pay your hospital bill?', '["Yes, up to UGX 2,000,000", "No, only death is covered"]', 0,
            'Medical bills after an accident are covered, up to UGX 2,000,000.');

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 3, 'not_covered', 'What is not covered', '',
            '[{"tone": "not_covered", "label": "Illness", "text": "Malaria, diabetes or any sickness"},
              {"tone": "not_covered", "label": "Drink and drugs", "text": "Accidents while drunk or on drugs"},
              {"tone": "not_covered", "label": "Dangerous sports", "text": "Motor racing and similar activities"}]',
            'Section 2', true, true)
    returning id into c;
    insert into checks (insurer_id, card_id, question, options, correct_index, explanation)
    values (ins, c, 'You are admitted to hospital with malaria. Does this cover pay?', '["Yes", "No", "Only after 90 days"]', 1,
            'This is accident cover only. Illness such as malaria is not covered; health cover pays for that.');

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 4, 'limit', 'The most it pays', 'The most paid for one accident is UGX 10,000,000, whatever happened.',
            '[]', 'Section 3', true, false);

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 5, 'waiting_period', 'When cover starts',
            'There is no waiting period. Accidents are covered from the start date on your policy.',
            '[]', 'Section 4', true, false);

    insert into cards (insurer_id, version_id, position, type, title, body, points, example, clause_ref, is_key_fact, critical)
    values (ins, v, 6, 'excess', 'What you pay yourself on a claim',
            'You pay the first UGX 50,000 of each medical bill yourself. This is called the excess. The insurer pays the rest, up to the limit.',
            '[]', 'Example: a bill of UGX 300,000 means you pay UGX 50,000 and the insurer pays UGX 250,000.',
            'Section 5', true, true)
    returning id into c;
    insert into checks (insurer_id, card_id, question, options, correct_index, explanation)
    values (ins, c, 'Your medical bill is UGX 300,000. How much does the insurer pay?', '["UGX 300,000", "UGX 250,000", "UGX 50,000"]', 1,
            'You pay the first UGX 50,000 (the excess), so the insurer pays UGX 250,000.');

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 7, 'how_to_claim', 'How and when to claim',
            'Tell the insurer within 30 days of the accident. Send the hospital bill and a medical report from the app.',
            '[]', 'Section 6', true, false);

    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 8, 'rights', 'If you disagree',
            'Ask the insurer to review the decision first. You can then complain to the Insurance Regulatory Authority (IRA) and appeal to the Insurance Appeals Tribunal.',
            '[]', null, true, false);

    insert into cards (insurer_id, version_id, position, type, eyebrow, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 9, 'general', 'MORE DETAIL', 'Who can you name for the death benefit?',
            'Anyone you choose: a spouse, a child, a parent or a friend. You can split the money between several people.',
            '[]', 'Section 7', false, false);

    update content_versions
    set status = 'in_review', submitted_by = editor, submitted_at = now() - interval '2 days'
    where id = v;
    update content_versions
    set status = 'published', approved_by = approver, approved_at = now() - interval '1 day', published_at = now() - interval '1 day'
    where id = v;
end;
$$;

-- Funeral Cover: the made-up product of the Figma beneficiary screens (SRS 1.6). Its cover amount,
-- premium, payout time, exclusion and questions are placeholders (demo figures, not an offer).
insert into products (insurer_id, code, name, summary, category, business_class, claim_notice_days, payment_frequencies,
                      beneficiaries)
select i.id, 'funeral', 'Funeral Cover', 'A lump sum for a funeral, paid to the people you name.', 'funeral', 'life', 90,
       '[{"frequency": "monthly", "enabled": true, "loading_pct": 5}, {"frequency": "yearly", "enabled": true}]'::jsonb, 'required'
from insurers i where i.code = 'demo'
on conflict (insurer_id, code) do nothing;

-- Who receives the payout: offered on Personal Accident (FR-P-14)
update products set beneficiaries = 'offered'
where code = 'personal-accident' and beneficiaries = 'none' and insurer_id = (select id from insurers where code = 'demo');

do $$
declare
    ins uuid;
    prod uuid;
    editor uuid;
    approver uuid;
    v uuid;
    c uuid;
begin
    select id into ins from insurers where code = 'demo';
    select id into prod from products where insurer_id = ins and code = 'funeral';
    if exists (select 1 from content_versions where product_id = prod) then
        return;
    end if;
    select id into editor from staff_users where email = 'content.editor@demo.ugainsurance.test';
    select id into approver from staff_users where email = 'compliance.officer@demo.ugainsurance.test';

    insert into content_versions (insurer_id, product_id, language, version_no, title, policy_wording, three_points,
                                  status, created_by)
    values (ins, prod, 'en', 1, 'Funeral Cover',
            'Demo wording for development only. Replace it with the insurer''s approved policy wording.',
            '["Illness is covered after 6 months; accidents from day one", "The people you name share the payout", "Claim within 90 days with the death certificate"]',
            'draft', editor)
    returning id into v;

    insert into cards (insurer_id, version_id, position, type, eyebrow, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 1, 'general', 'FUNERAL COVER', 'What this cover is',
            'A lump sum paid to the people you name, to pay for a funeral.',
            '[]', null, true, false);
    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 2, 'covered', 'What is covered', '',
            '[{"tone": "covered", "label": "Death benefit", "text": "UGX 3,000,000 paid to the people you name"},
              {"tone": "covered", "label": "Illness and accident cover", "text": "Illness after the waiting period, accidents from day one"}]',
            'Section 1', true, true)
    returning id into c;
    insert into checks (insurer_id, card_id, question, options, correct_index, explanation)
    values (ins, c, 'Who receives the payout?', '["The people you name", "The hospital", "The insurer keeps it"]', 0,
            'The payout goes to the beneficiaries you name, in the shares you choose.');
    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 3, 'not_covered', 'What is not covered', '',
            '[{"tone": "not_covered", "label": "Early illness", "text": "Death from illness in the first 6 months"},
              {"tone": "not_covered", "label": "False answers", "text": "Cover can be cancelled if answers were not true"}]',
            'Section 2', true, false);
    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 4, 'limit', 'The most it pays', 'One payout of UGX 3,000,000, shared between the people you name.',
            '[]', 'Section 3', true, false);
    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 5, 'waiting_period', 'When cover starts',
            'Accidents are covered from the day cover starts. Death from illness is covered after 6 months.',
            '[]', 'Section 4', true, true)
    returning id into c;
    insert into checks (insurer_id, card_id, question, options, correct_index, explanation)
    values (ins, c, 'Cover started 2 months ago. Is death from illness covered yet?', '["Yes", "No, only after 6 months"]', 1,
            'Illness is covered after a 6-month waiting period; accidents are covered from day one.');
    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 6, 'excess', 'What you pay yourself on a claim',
            'Some covers make you pay part of each claim yourself. This is called the excess. Funeral Cover has none: the full amount is paid.',
            '[]', 'Section 5', true, false);
    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 7, 'how_to_claim', 'How and when to claim',
            'A person you named claims within 90 days, from the app or a branch, with the death certificate.',
            '[]', 'Section 6', true, true)
    returning id into c;
    insert into checks (insurer_id, card_id, question, options, correct_index, explanation)
    values (ins, c, 'How long do the people you name have to claim?', '["7 days", "90 days", "1 year"]', 1,
            'A claim must reach the insurer within 90 days of the death.');
    insert into cards (insurer_id, version_id, position, type, title, body, points, clause_ref, is_key_fact, critical)
    values (ins, v, 8, 'rights', 'If you disagree',
            'Ask the insurer to review the decision first. You can then complain to the Insurance Regulatory Authority (IRA) and appeal to the Insurance Appeals Tribunal.',
            '[]', null, true, false);

    update content_versions set status = 'in_review', submitted_by = editor, submitted_at = now() - interval '2 days' where id = v;
    update content_versions set status = 'published', approved_by = approver, approved_at = now() - interval '1 day',
                                published_at = now() - interval '1 day' where id = v;
end;
$$;

-- Proposal forms (FR-P-01). Material-fact questions say why they are asked (FR-P-03); answers
-- to health questions are stored encrypted (SDD 5.2.3).
do $$
declare
    ins uuid;
    motor uuid;
    pa uuid;
    fun uuid;
begin
    select id into ins from insurers where code = 'demo';
    select id into motor from products where insurer_id = ins and code = 'motor-tp';
    select id into pa from products where insurer_id = ins and code = 'personal-accident';
    select id into fun from products where insurer_id = ins and code = 'funeral';

    if not exists (select 1 from proposal_fields where product_id = motor) then
        insert into proposal_fields (insurer_id, product_id, position, field_key, label, field_type, required, options,
                                     is_material_fact, why_asked, is_health, help)
        values
            (ins, motor, 1, 'date_of_birth', 'Date of birth', 'date', true, null, false, null, false, null),
            (ins, motor, 2, 'district', 'District', 'select', true,
             '["Kampala", "Wakiso", "Mukono", "Mbarara", "Gulu", "Jinja", "Mbale", "Other"]', false, null, false, null),
            (ins, motor, 3, 'national_id', 'National ID number', 'national_id', true, null, false, null, false,
             'Kept encrypted and shown to staff only in part'),
            (ins, motor, 4, 'registration', 'Number plate', 'text', true, null, false, null, false, 'For example UBA 123X'),
            (ins, motor, 5, 'make_model', 'Make and model', 'text', true, null, false, null, false, 'For example Toyota Premio'),
            (ins, motor, 6, 'vehicle_use', 'What is the vehicle used for?', 'select', true,
             '["Private", "Taxi or hire", "Boda boda", "Goods"]', true,
             'Why we ask: vehicles used for hire are on the road more, so the risk and price differ.', false, null),
            (ins, motor, 7, 'accidents_3_years', 'Has the driver had an accident in the last 3 years?', 'boolean', true, null, true,
             'Why we ask: past accidents help decide the price of cover.', false, null),
            (ins, motor, 8, 'photo_front', 'Front of the vehicle', 'photo', true, null, false, null, false, 'Show the number plate'),
            (ins, motor, 9, 'photo_back', 'Back of the vehicle', 'photo', true, null, false, null, false, null),
            (ins, motor, 10, 'id_document', 'National ID, front and back', 'document', true, null, false, null, false, null);
    end if;

    if not exists (select 1 from proposal_fields where product_id = pa) then
        insert into proposal_fields (insurer_id, product_id, position, field_key, label, field_type, required, options,
                                     is_material_fact, why_asked, is_health, help)
        values
            (ins, pa, 1, 'date_of_birth', 'Date of birth', 'date', true, null, false, null, false, null),
            (ins, pa, 2, 'occupation', 'What work do you do?', 'text', true, null, true,
             'Why we ask: some work carries more risk of accidents.', false, 'For example teacher, boda rider, farmer'),
            (ins, pa, 3, 'dangerous_activities', 'Do you take part in motor racing, mining or similar?', 'boolean', true, null, true,
             'Why we ask: these activities are not covered, and we need to know before we quote.', false, null),
            (ins, pa, 4, 'disability', 'Do you have a disability or an injury that is still being treated?', 'boolean', true, null, true,
             'Why we ask: an injury that started before cover is not covered.', true, null),
            (ins, pa, 5, 'disability_detail', 'If yes, tell us about it', 'text', false, null, false, null, true, null),
            (ins, pa, 6, 'id_document', 'National ID, front and back', 'document', true, null, false, null, false, null);
    end if;

    if not exists (select 1 from proposal_fields where product_id = fun) then
        insert into proposal_fields (insurer_id, product_id, position, field_key, label, field_type, required, options,
                                     is_material_fact, why_asked, is_health, help)
        values
            (ins, fun, 1, 'date_of_birth', 'Date of birth', 'date', true, null, false, null, false, null),
            (ins, fun, 2, 'district', 'District', 'select', true,
             '["Kampala", "Wakiso", "Mukono", "Mbarara", "Gulu", "Jinja", "Mbale", "Other"]', false, null, false, null),
            (ins, fun, 3, 'serious_illness', 'Have you been treated for a serious illness in the last 2 years?', 'boolean', true, null, true,
             'Why we ask: it decides when illness is covered.', true, null),
            (ins, fun, 4, 'illness_detail', 'If yes, which illness and when?', 'text', false, null, false, null, true, null),
            (ins, fun, 5, 'id_document', 'National ID, front and back', 'document', true, null, false, null, false, null);
    end if;
end;
$$;

-- Glossary (FR-L-08): insurance terms in plain words, and what each means on a product.
-- Definitions are reviewed like cards (NFR-U-01); demo text.
insert into glossary_terms (insurer_id, language, term, aliases, definition, also_called, card_type)
select i.id, 'en', g.term, g.aliases::jsonb, g.definition, g.also_called, g.card_type
from insurers i
cross join (values
    ('excess', '["excesses"]', 'The part of each claim you pay yourself. The insurer pays the rest, up to your limit.', 'a deductible', 'excess'),
    ('waiting period', '["waiting periods"]', 'Time after your cover starts when some things are not covered yet. Claims for them in that time are not paid.', null, 'waiting_period'),
    ('sum insured', '[]', 'The most the insurer will pay under your policy.', 'the cover amount', 'limit'),
    ('premium', '["premiums"]', 'What you pay for your cover, once a year or in instalments.', null, null),
    ('beneficiary', '["beneficiaries"]', 'A person you name to receive the payout, with their share.', 'a nominee', null),
    ('third party', '["third-party"]', 'Another person: not you and not the insurer, such as someone hurt in an accident you cause.', null, 'covered'),
    ('lump sum', '[]', 'The whole amount paid at once, in one payment.', null, null),
    ('policy wording', '[]', 'The full legal text of your policy. The cards summarise it; if they differ, the wording applies.', null, null),
    ('Insurance Regulatory Authority', '["IRA"]', 'The government body that supervises insurers in Uganda. You can complain to it if the insurer does not resolve your complaint.', null, 'rights'),
    ('Insurance Appeals Tribunal', '[]', 'An independent body that hears appeals against decisions of an insurer or the IRA.', null, 'rights')
) as g (term, aliases, definition, also_called, card_type)
where i.code = 'demo'
on conflict (insurer_id, language, lower(term)) do nothing;

insert into glossary_examples (insurer_id, term_id, product_id, example)
select t.insurer_id, t.id, p.id, e.example
from (values
    ('excess', 'personal-accident', 'You pay the first UGX 50,000 of each medical bill. If the bill is UGX 300,000, the insurer pays UGX 250,000.'),
    ('excess', 'motor-tp', 'This cover has no excess: the injured person is paid in full, up to the limits.'),
    ('excess', 'funeral', 'Funeral Cover has no excess: the full amount is paid.'),
    ('waiting period', 'funeral', 'Death from illness is covered only after 6 months. Accidents are covered from day one.'),
    ('waiting period', 'personal-accident', 'There is no waiting period: accidents are covered from the day cover starts.'),
    ('waiting period', 'motor-tp', 'There is no waiting period: cover starts on the date on your certificate.'),
    ('sum insured', 'funeral', 'UGX 3,000,000, shared between the people you name.'),
    ('beneficiary', 'funeral', 'You choose who receives the payout and how much each person gets. The shares total 100%.'),
    ('beneficiary', 'personal-accident', 'The death benefit of UGX 10,000,000 goes to the people you name.')
) as e (term, product, example)
join glossary_terms t on lower(t.term) = lower(e.term) and t.language = 'en'
join products p on p.code = e.product and p.insurer_id = t.insurer_id
where t.insurer_id = (select id from insurers where code = 'demo')
on conflict (term_id, product_id) do nothing;

-- Dev databases seeded before 19 Dec 2026 labelled Funeral Cover "illustrative". Its published
-- version can never be edited, so publish a clean version 2 and retire version 1 (dev data only).
update products set name = 'Funeral Cover', summary = 'A lump sum for a funeral, paid to the people you name.'
where code = 'funeral' and name like '%(illustrative)%';
update proposal_fields set why_asked = 'Why we ask: it decides when illness is covered.'
where why_asked like '%(Illustrative question.)%';
update glossary_examples set example = replace(example, ' (illustrative)', '') where example like '%(illustrative)%';

do $$
declare
    ins uuid;
    prod uuid;
    old uuid;
    v uuid;
    nc uuid;
    editor uuid;
    approver uuid;
    c record;
begin
    select id into ins from insurers where code = 'demo';
    select id into prod from products where insurer_id = ins and code = 'funeral';
    select id into old from content_versions
    where product_id = prod and status = 'published' and title like '%(illustrative)%';
    if old is null then
        return;
    end if;
    select id into editor from staff_users where email = 'content.editor@demo.ugainsurance.test';
    select id into approver from staff_users where email = 'compliance.officer@demo.ugainsurance.test';

    insert into content_versions (insurer_id, product_id, language, version_no, title, policy_wording, three_points,
                                  status, created_by)
    select insurer_id, product_id, language,
           (select max(version_no) + 1 from content_versions where product_id = prod and language = 'en'),
           'Funeral Cover', 'Demo wording for development only. Replace it with the insurer''s approved policy wording.',
           three_points, 'draft', editor
    from content_versions where id = old
    returning id into v;

    for c in select * from cards where version_id = old order by position loop
        insert into cards (insurer_id, version_id, position, type, eyebrow, title, body, points, example, clause_ref,
                           is_key_fact, critical)
        values (c.insurer_id, v, c.position, c.type, replace(c.eyebrow, ' · ILLUSTRATIVE', ''), c.title,
                replace(replace(c.body, ' The figures here are illustrative.', ''), ' (illustrative)', ''),
                replace(c.points::text, ' (illustrative)', '')::jsonb, c.example, c.clause_ref, c.is_key_fact, c.critical)
        returning id into nc;
        insert into checks (insurer_id, card_id, question, options, correct_index, explanation)
        select insurer_id, nc, question, options, correct_index, explanation from checks where card_id = c.id;
    end loop;

    update content_versions set status = 'retired', retired_at = now() where id = old;
    update content_versions set status = 'in_review', submitted_by = editor, submitted_at = now() where id = v;
    update content_versions set status = 'published', approved_by = approver, approved_at = now(), published_at = now()
    where id = v;
end;
$$;
