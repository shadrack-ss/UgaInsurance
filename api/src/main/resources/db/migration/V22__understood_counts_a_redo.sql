-- V22: a right answer on a redo counts towards Understood.
-- correct_first stays as it was (the first answer, kept for analytics); correct_ever is what the score counts:
-- true once the client has answered the check right on any try.
alter table reading_progress add column correct_ever boolean;
update reading_progress set correct_ever = correct_first where correct_first is not null;
