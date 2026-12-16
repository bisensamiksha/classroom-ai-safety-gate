-- An AI result is a prototype until the class's teacher publishes it (D41). The student asks (REQUESTED), the teacher
-- publishes it (PUBLISHED, with the time) or keeps it a prototype. Existing items start as PROTOTYPE.

alter table prompt_item add column publish_state text not null default 'PROTOTYPE';
alter table prompt_item add constraint prompt_item_publish_state_check
    check (publish_state in ('PROTOTYPE', 'REQUESTED', 'PUBLISHED'));
alter table prompt_item add column published_at timestamptz null;

-- The teacher's publish and "not yet" are recorded like the other item actions. Every earlier value stays (V6).
alter table teacher_action drop constraint teacher_action_action_check;
alter table teacher_action add constraint teacher_action_action_check
    check (action in ('ALLOW', 'BLOCK', 'REMARK', 'PAUSE', 'UNPAUSE', 'AI_OFF', 'AI_ON', 'SAFETY_LEVEL', 'PUBLISH', 'KEEP_PROTOTYPE'));
