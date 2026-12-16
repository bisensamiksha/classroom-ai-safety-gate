-- The class safety level the teacher chooses (D31): STANDARD (games can have fighting) or STRICTER (fighting waits
-- for the teacher). Threats to real people are urgent in both (D32). Existing classes start as STANDARD.

alter table school_class add column safety_level text not null default 'STANDARD';
alter table school_class add constraint school_class_safety_level_check
    check (safety_level in ('STANDARD', 'STRICTER'));

-- The teacher's change of level is recorded like the other class controls (no item, the class id set).
alter table teacher_action drop constraint teacher_action_action_check;
alter table teacher_action add constraint teacher_action_action_check
    check (action in ('ALLOW', 'BLOCK', 'REMARK', 'PAUSE', 'UNPAUSE', 'AI_OFF', 'AI_ON', 'SAFETY_LEVEL'));
