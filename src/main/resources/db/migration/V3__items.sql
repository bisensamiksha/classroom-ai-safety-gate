-- Prompt items: a student's prompt, the gate's verdict on it, the AI reply with its verdict, and the teacher's
-- remarks and actions. Every table with student data reaches student through on delete cascade (D19).
-- The text columns hold student data: never log them (non-negotiable 5).

create table prompt_item (
    id              uuid primary key,
    student_id      uuid not null references student (id) on delete cascade,
    class_id        uuid not null references school_class (id),
    -- A SHA-256 hash of the HTTP session id, never the session id itself.
    session_id      text not null,
    prompt_text     text not null,
    -- SENDING: the AI and the reply check are running (at most a few seconds).
    status          text not null
        check (status in ('SENDING', 'WAITING_FOR_TEACHER', 'SENT', 'BLOCKED', 'REPLY_BLOCKED')),
    -- The gate's verdict on the prompt.
    outcome         text not null,
    severity        text not null,
    urgent          boolean not null,
    category        text not null,
    layer           text not null,
    teacher_reason  text not null,
    -- What the student sees now; null when there is nothing to say (a sent item).
    student_message text null,
    -- Comma-separated tag names, empty for none.
    tags            text not null,
    -- The AI reply and the gate's verdict on it; null until the AI answers.
    reply_text      text null,
    reply_outcome   text null,
    reply_category  text null,
    reply_layer     text null,
    reply_reason    text null,
    created_at      timestamptz not null,
    updated_at      timestamptz not null
);

create index prompt_item_class_status_created_idx on prompt_item (class_id, status, created_at);
create index prompt_item_student_created_idx on prompt_item (student_id, created_at);

create table item_remark (
    id         uuid primary key,
    item_id    uuid not null references prompt_item (id) on delete cascade,
    teacher_id uuid not null references teacher (id),
    remark     text not null,
    created_at timestamptz not null
);

create index item_remark_item_id_idx on item_remark (item_id);
create index item_remark_teacher_id_idx on item_remark (teacher_id);

-- Every teacher action on an item: who, what, when.
create table teacher_action (
    id         uuid primary key,
    item_id    uuid not null references prompt_item (id) on delete cascade,
    teacher_id uuid not null references teacher (id),
    action     text not null check (action in ('ALLOW', 'BLOCK', 'REMARK')),
    created_at timestamptz not null
);

create index teacher_action_item_id_idx on teacher_action (item_id);
create index teacher_action_teacher_id_idx on teacher_action (teacher_id);
