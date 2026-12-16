-- Tests only (spring.flyway.locations in src/test/resources/config/application.properties): a second teacher with a
-- class and a student, for the "other teacher" access checks (non-negotiable 4). The demo has one class (V7).
-- New ids, not V2's: V7 deleted those. Fake data only; the ids are in src/test/kotlin/com/classroomgate/SeedIds.kt.
-- V900 runs after every main migration, because each test run starts on a fresh database.

insert into teacher (id, username, display_name) values
    ('11111111-0000-4000-8000-000000000901', 'teacher-okafor', 'Mr Okafor');

insert into school_class (id, name, school_name, teacher_id) values
    ('22222222-0000-4000-8000-000000000901', '9A App Builders', 'Lakeside School', '11111111-0000-4000-8000-000000000901');

-- No nickname: the login page shows the username instead (FakeLoginTest).
insert into student (id, username, nickname, class_id) values
    ('33333333-0000-4000-8000-000000000901', 'student-9e4b', null, '22222222-0000-4000-8000-000000000901');
