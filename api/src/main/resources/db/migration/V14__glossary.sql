-- V14: the glossary (FR-L-08, SDD 3.2.1 ii). Insurance terms in a card open their entry when
-- tapped: a plain definition, what it means on this product, and the card that covers it.
-- Kept apart from content versions, so a better definition reaches every card at once.

create table glossary_terms (
    id           uuid primary key default gen_random_uuid(),
    insurer_id   uuid not null references insurers (id),
    language     text not null default 'en' check (language in ('en', 'lg', 'nyn', 'sw')),
    term         text not null check (length(btrim(term)) between 2 and 40),
    aliases      jsonb not null default '[]'::jsonb check (jsonb_typeof(aliases) = 'array'),  -- other forms: "excesses"
    definition   text not null check (array_length(regexp_split_to_array(btrim(definition), '\s+'), 1) <= 40),
    also_called  text,                                      -- "a deductible"
    card_type    text check (card_type in ('covered', 'not_covered', 'limit', 'waiting_period', 'excess',
                                           'how_to_claim', 'rights', 'general')),  -- "More on card N"
    active       boolean not null default true,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz
);
create unique index ux_glossary_terms_term on glossary_terms (insurer_id, language, lower(term));
create index ix_glossary_terms_insurer on glossary_terms (insurer_id);

-- What a term means on one product: "Your excess is UGX 50,000 ..." (Figma glossary overlay)
create table glossary_examples (
    id          uuid primary key default gen_random_uuid(),
    insurer_id  uuid not null references insurers (id),
    term_id     uuid not null references glossary_terms (id),
    product_id  uuid not null references products (id),
    example     text not null check (array_length(regexp_split_to_array(btrim(example), '\s+'), 1) <= 40),
    created_at  timestamptz not null default now(),
    updated_at  timestamptz,
    unique (term_id, product_id)
);
create index ix_glossary_examples_insurer on glossary_examples (insurer_id);
create index ix_glossary_examples_product on glossary_examples (product_id);
