-- Dev seed: the ceiling each role's payout approval limit can be set to (SDD 3.7.5 v). Limits are data, not code.
-- Not yet validated with the Insurance Training College supervisors; the figures are placeholders.
insert into role_permission (insurer_id, role, permission, default_limit_ugx, ceiling_ugx)
select i.id, v.role, 'approve_payout', v.default_limit, v.ceiling
from insurers i
cross join (values ('claims_officer', 2000000, 5000000), ('claims_manager', 20000000, 50000000)) as v (role, default_limit, ceiling)
where i.code = 'demo'
on conflict (insurer_id, role, permission) do update
    set default_limit_ugx = excluded.default_limit_ugx, ceiling_ugx = excluded.ceiling_ugx, updated_at = now();
