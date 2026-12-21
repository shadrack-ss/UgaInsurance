-- V20: changing how staff sign in is a second-person action (Day 9; SRS FR-S-19, SDD 6.6)
-- A wrong issuer or domain would lock every member of staff out, so a second administrator reads it first.
alter table approval drop constraint approval_action_check;
alter table approval add constraint approval_action_check check (action in (
    'application_decline', 'claim_decline', 'claim_approve_above_limit',
    'policy_cancel', 'refund', 'role_change', 'limit_change',
    'staff_permission_grant', 'staff_permission_withdraw', 'config_publish', 'staff_signin_change'));
