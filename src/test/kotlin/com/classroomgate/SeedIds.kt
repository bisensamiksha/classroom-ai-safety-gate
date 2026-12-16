package com.classroomgate

import java.util.UUID

/**
 * The fixed ids of the seed data. Fake data only.
 * The demo (`V2__seed.sql`, `V7__one_demo_class.sql`): Ms Rivera's class 7B with five students.
 * Tests only (`src/test/resources/db/testdata/V900__second_class_for_tests.sql`): Mr Okafor's class 9A with one
 * student, for the "other teacher" access checks.
 */
object SeedIds {
	val TEACHER_RIVERA: UUID = UUID.fromString("11111111-0000-4000-8000-000000000001")
	val CLASS_7B: UUID = UUID.fromString("22222222-0000-4000-8000-000000000001")

	val STUDENT_7F3A: UUID = UUID.fromString("33333333-0000-4000-8000-000000000001")
	val STUDENT_2C9E: UUID = UUID.fromString("33333333-0000-4000-8000-000000000002")
	val STUDENT_5B1D: UUID = UUID.fromString("33333333-0000-4000-8000-000000000003")
	val STUDENT_8D4E: UUID = UUID.fromString("33333333-0000-4000-8000-000000000004")
	val STUDENT_1A6C: UUID = UUID.fromString("33333333-0000-4000-8000-000000000005")

	/** Tests only: the other teacher, their class and its student. */
	val TEACHER_OKAFOR: UUID = UUID.fromString("11111111-0000-4000-8000-000000000901")
	val CLASS_9A: UUID = UUID.fromString("22222222-0000-4000-8000-000000000901")
	val STUDENT_9E4B: UUID = UUID.fromString("33333333-0000-4000-8000-000000000901")
}
