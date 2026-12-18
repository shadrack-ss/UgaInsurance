-- Development and test data only. Loaded when the "dev" profile is active (application-dev.yml);
-- never in staging or production. Repeatable: Flyway re-runs it when this file changes.

insert into insurers (code, name, sms_sender_name, colours)
values ('demo', 'Demo Insurance Uganda', 'DemoIns', '{"primary": "#0B5FFF"}')
on conflict (code) do nothing;
