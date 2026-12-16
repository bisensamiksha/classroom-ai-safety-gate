-- The demo shows one teacher with five students: Ms Rivera's class 7B with Sam, Ava, Leo, Mia and Noor.
-- Mia (student-8d4e) and student-1a6c move from 9A into 7B; student-1a6c gets the nickname Noor. Then everything of
-- class 9A and Mr Okafor goes, in foreign-key order. Fake data only. The tests add a second class of their own
-- (src/test/resources/db/testdata/), for the "other teacher" access checks.

-- Items of class 9A and everything Mr Okafor did: teacher actions, then remarks, then the items.
delete from teacher_action
where teacher_id = '11111111-0000-4000-8000-000000000002'
   or class_id = '22222222-0000-4000-8000-000000000002'
   or item_id in (select id from prompt_item where class_id = '22222222-0000-4000-8000-000000000002');

delete from item_remark
where teacher_id = '11111111-0000-4000-8000-000000000002'
   or item_id in (select id from prompt_item where class_id = '22222222-0000-4000-8000-000000000002');

delete from prompt_item where class_id = '22222222-0000-4000-8000-000000000002';

-- A pause set in 9A was Mr Okafor's: the two students start in 7B with AI on.
update student set class_id = '22222222-0000-4000-8000-000000000001', ai_paused = false
where id in ('33333333-0000-4000-8000-000000000004', '33333333-0000-4000-8000-000000000005');

update student set nickname = 'Noor' where id = '33333333-0000-4000-8000-000000000005';

delete from school_class where id = '22222222-0000-4000-8000-000000000002';

delete from teacher where id = '11111111-0000-4000-8000-000000000002';
