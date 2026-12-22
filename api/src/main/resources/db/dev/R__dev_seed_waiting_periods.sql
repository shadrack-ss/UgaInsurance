-- The demo funeral cover's 6-month wait for death from illness: these quote lines fall away on
-- renewal once it has been served (FR-M-07). They repeat the wording in R__dev_seed.
update products set waiting_periods = '[{"months": 6, "terms": [
    "Early illness: Death from illness in the first 6 months",
    "Accidents are covered from the day cover starts. Death from illness is covered after 6 months."]}]'::jsonb
where code = 'funeral';
