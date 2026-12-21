-- V19: what a role, limit or permission change needs to say (Day 9; SRS FR-S-11; SDD 3.7.5)

-- A request to change someone's role or permission has to carry the new value: the new role, or the permission
-- to grant or withdraw. Limits already use amount_ugx.
alter table approval add column payload text;
