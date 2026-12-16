-- People and classes. Non-negotiable 1: a student is a pseudonymous username in a class.
-- Never add email, birth date, phone, address or real-name columns to student (StudentPrivacyTest checks this).

create table teacher (
    id           uuid primary key,
    username     text not null unique,
    display_name text not null
);

create table school_class (
    id          uuid primary key,
    name        text not null,
    school_name text not null,
    teacher_id  uuid not null references teacher (id)
);

create index school_class_teacher_id_idx on school_class (teacher_id);

create table student (
    id       uuid primary key,
    username text not null unique,
    -- Optional, set by the teacher.
    nickname text null,
    class_id uuid not null references school_class (id)
);

create index student_class_id_idx on student (class_id);
