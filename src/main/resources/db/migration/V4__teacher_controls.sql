-- Teacher controls: pause one student's AI, switch AI off for a class with a reason.
-- The reason is teacher-written text: never log it (non-negotiable 5).

alter table student add column ai_paused boolean not null default false;

alter table school_class add column ai_enabled boolean not null default true;
alter table school_class add column ai_off_reason text null;

-- These actions are on a student or a class, not on an item.
alter table teacher_action alter column item_id drop not null;
alter table teacher_action add column student_id uuid null references student (id) on delete cascade;
alter table teacher_action add column class_id uuid null references school_class (id);

alter table teacher_action drop constraint teacher_action_action_check;
alter table teacher_action add constraint teacher_action_action_check
    check (action in ('ALLOW', 'BLOCK', 'REMARK', 'PAUSE', 'UNPAUSE', 'AI_OFF', 'AI_ON'));

create index teacher_action_student_id_idx on teacher_action (student_id);
create index teacher_action_class_id_idx on teacher_action (class_id);
