-- The gate's urgent flag and severity on the AI reply, so an urgent reply reaches the teacher like an urgent prompt.
-- Existing rows: not urgent, no severity (their reply check ran before these columns existed).
alter table prompt_item add column reply_urgent boolean not null default false;
alter table prompt_item add column reply_severity text null;
