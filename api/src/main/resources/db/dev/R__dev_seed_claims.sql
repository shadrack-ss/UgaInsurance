-- Claim types, deadlines and checklists for the demo products (FR-C-01, FR-C-02). Demo wording only.
-- "health" marks a type whose details describe an illness, injury or treatment (FR-S-18).
-- A checklist line with "photo" must be taken in the app, so it carries time and place (FR-C-03).
update products set claim_types = '[
  {"code": "injury_to_others", "label": "Someone was hurt", "health": true,
   "description": "A person was injured or died because of an accident involving your vehicle.",
   "checklist": [
     {"key": "police", "label": "Police report or police reference number", "kind": "police_report", "required": true},
     {"key": "medical", "label": "Medical report or hospital bill", "kind": "medical_report", "required": true},
     {"key": "id", "label": "ID of the injured person", "kind": "id_copy", "required": false}]},
  {"code": "damage_to_property", "label": "Someone''s property was damaged", "health": false,
   "description": "Another person''s vehicle or property was damaged in an accident involving your vehicle.",
   "checklist": [
     {"key": "photo", "label": "Photos of the damage", "kind": "damage_photo", "required": true, "photo": true},
     {"key": "police", "label": "Police report or police reference number", "kind": "police_report", "required": true},
     {"key": "quote", "label": "Repair quote or invoice", "kind": "invoice", "required": false}]}
]'::jsonb
where code = 'motor-tp' and claim_types = '[]'::jsonb;

update products set claim_types = '[
  {"code": "accident_injury", "label": "I was injured in an accident", "health": true,
   "description": "You were hurt in an accident and need treatment or cannot work.",
   "checklist": [
     {"key": "medical", "label": "Medical report from the hospital or clinic", "kind": "medical_report", "required": true},
     {"key": "bills", "label": "Hospital bills and receipts", "kind": "invoice", "required": true},
     {"key": "police", "label": "Police report, if the police were told", "kind": "police_report", "required": false}]},
  {"code": "accidental_death", "label": "The insured person died in an accident", "health": false,
   "description": "For the family of a person who died because of an accident.",
   "checklist": [
     {"key": "death", "label": "Death certificate or burial permit", "kind": "death_certificate", "required": true},
     {"key": "police", "label": "Police report", "kind": "police_report", "required": true},
     {"key": "id", "label": "ID of the person claiming", "kind": "id_copy", "required": true}]}
]'::jsonb
where code = 'personal-accident' and claim_types = '[]'::jsonb;

update products set claim_types = '[
  {"code": "death_of_insured", "label": "The insured person has died", "health": false,
   "description": "The funeral lump sum is paid to the people named when the cover was bought.",
   "checklist": [
     {"key": "death", "label": "Death certificate or burial permit", "kind": "death_certificate", "required": true},
     {"key": "id", "label": "ID of the person claiming", "kind": "id_copy", "required": true},
     {"key": "invoice", "label": "Funeral invoice, if you have one", "kind": "invoice", "required": false}]}
]'::jsonb
where code = 'funeral' and claim_types = '[]'::jsonb;
