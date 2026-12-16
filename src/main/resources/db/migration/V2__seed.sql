-- Fake seed data for the fake login (D6). No real people.
-- Fixed ids so tests can reference them (src/test/kotlin/com/classroomgate/SeedIds.kt).

insert into teacher (id, username, display_name) values
    ('11111111-0000-4000-8000-000000000001', 'teacher-rivera', 'Ms Rivera'),
    ('11111111-0000-4000-8000-000000000002', 'teacher-okafor', 'Mr Okafor');

insert into school_class (id, name, school_name, teacher_id) values
    ('22222222-0000-4000-8000-000000000001', '7B App Builders', 'Northfield School', '11111111-0000-4000-8000-000000000001'),
    ('22222222-0000-4000-8000-000000000002', '9A App Builders', 'Lakeside School', '11111111-0000-4000-8000-000000000002');

insert into student (id, username, nickname, class_id) values
    ('33333333-0000-4000-8000-000000000001', 'student-7f3a', 'Sam', '22222222-0000-4000-8000-000000000001'),
    ('33333333-0000-4000-8000-000000000002', 'student-2c9e', 'Ava', '22222222-0000-4000-8000-000000000001'),
    ('33333333-0000-4000-8000-000000000003', 'student-5b1d', 'Leo', '22222222-0000-4000-8000-000000000001'),
    ('33333333-0000-4000-8000-000000000004', 'student-8d4e', 'Mia', '22222222-0000-4000-8000-000000000002'),
    ('33333333-0000-4000-8000-000000000005', 'student-1a6c', null, '22222222-0000-4000-8000-000000000002');
