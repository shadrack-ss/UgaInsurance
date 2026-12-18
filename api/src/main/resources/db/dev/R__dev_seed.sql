-- Development and test data only. Loaded when the "dev" profile is active (application-dev.yml);
-- never in staging or production. Repeatable: Flyway re-runs it when this file changes.

insert into insurers (code, name, sms_sender_name, colours)
values ('demo', 'Demo Insurance Uganda', 'DemoIns', '{"primary": "#0B5FFF"}')
on conflict (code) do nothing;

-- Staff sign in through the local Keycloak realm (infra/keycloak). The domain check (FR-S-19)
-- uses the demo domain; the realm adds a matching "hd" claim like Google Workspace would.
update insurers
set settings = settings || jsonb_build_object(
        'staffSignIn', jsonb_build_object(
            'provider', 'oidc',
            'domain', 'demo.ugainsurance.test',
            'issuer', 'http://localhost:8180/realms/ugainsurance',
            'audience', 'ugainsurance-api',
            'clientId', 'ugainsurance-dashboard'),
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
