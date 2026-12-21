-- V17: follow-up jobs (Day 8; SDD 3.2.3, 3.2.4, 3.5; SRS FR-C-12, FR-M-05, FR-M-06, FR-N-04)

-- 1. A claim past its stage target is flagged once, and the officer is asked for a written reason (FR-C-05)
alter table claims add column overdue_flagged_at timestamptz;

-- 2. An instalment that went unpaid: the client is told once
alter table payment_schedule add column late_notified_at timestamptz;

-- 3. Who declined a claim, so a different officer reviews it when the client asks (FR-C-12)
--    (decline_proposed_by already holds this; the review request is recorded in review_requested_at)
