package com.classroomgate

import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.testcontainers.postgresql.PostgreSQLContainer
import java.util.UUID
import kotlin.test.assertEquals

/**
 * V7 leaves the demo with one teacher, one class and five students. Each test runs the main migrations only (not the
 * test-only `db/testdata`) on its own new database in the test container: once on a fresh database, and once on a
 * database that already ran V1 to V6 and holds 9A data, like a demo database from before V7.
 */
@Import(TestcontainersConfiguration::class)
@SpringBootTest
class DemoSeedMigrationTest {

	@Autowired
	lateinit var postgres: PostgreSQLContainer

	@Autowired
	lateinit var jdbc: JdbcTemplate

	private val rivera = "11111111-0000-4000-8000-000000000001"
	private val okafor = "11111111-0000-4000-8000-000000000002"
	private val class7b = "22222222-0000-4000-8000-000000000001"
	private val class9a = "22222222-0000-4000-8000-000000000002"
	private val sam = "33333333-0000-4000-8000-000000000001"
	private val mia = "33333333-0000-4000-8000-000000000004"

	private fun newDatabase(): DriverManagerDataSource {
		val name = "seed_" + UUID.randomUUID().toString().replace("-", "")
		jdbc.execute("create database $name")
		return DriverManagerDataSource(
			"jdbc:postgresql://${postgres.host}:${postgres.getMappedPort(5432)}/$name", postgres.username, postgres.password,
		)
	}

	private fun migrate(db: DriverManagerDataSource, target: String = "latest") {
		Flyway.configure().dataSource(db).locations("classpath:db/migration").target(target).load().migrate()
	}

	private fun assertDemoSeed(db: JdbcTemplate) {
		assertEquals(listOf("teacher-rivera"), db.queryForList("select username from teacher", String::class.java))
		assertEquals(listOf("7B App Builders"), db.queryForList("select name from school_class", String::class.java))
		assertEquals(
			listOf("student-1a6c:Ziptiger", "student-2c9e:Starowl", "student-5b1d:Bluecomet", "student-7f3a:Pixelfox", "student-8d4e:Novabee"),
			db.queryForList("select username || ':' || nickname from student order by username", String::class.java),
		)
		assertEquals(5, db.queryForObject("select count(*) from student where class_id = ?::uuid", Int::class.java, class7b))
	}

	@Test
	fun `a fresh database has one teacher, one class and five students`() {
		val db = newDatabase()
		migrate(db)
		assertDemoSeed(JdbcTemplate(db))
	}

	@Test
	fun `a database that ran V1 to V6 with 9A data migrates, keeps 7B's data and removes 9A's`() {
		val ds = newDatabase()
		migrate(ds, "6")
		val db = JdbcTemplate(ds)
		val miaItem = UUID.randomUUID().toString()
		val samItem = UUID.randomUUID().toString()
		fun item(id: String, student: String, classId: String) = db.update(
			"""insert into prompt_item (id, student_id, class_id, session_id, prompt_text, status, outcome, severity, urgent,
			   category, layer, teacher_reason, tags, created_at, updated_at)
			   values (?::uuid, ?::uuid, ?::uuid, 'hash', 'make a quiz app', 'SENT', 'ALLOW', 'NONE', false, 'NONE', 'RULES',
			   '', '', now(), now())""",
			id, student, classId,
		)
		item(miaItem, mia, class9a)
		item(samItem, sam, class7b)
		db.update("insert into item_remark (id, item_id, teacher_id, remark, created_at) values (gen_random_uuid(), ?::uuid, ?::uuid, 'ok', now())", miaItem, okafor)
		db.update("insert into item_remark (id, item_id, teacher_id, remark, created_at) values (gen_random_uuid(), ?::uuid, ?::uuid, 'ok', now())", samItem, rivera)
		db.update("insert into teacher_action (id, item_id, teacher_id, action, created_at) values (gen_random_uuid(), ?::uuid, ?::uuid, 'ALLOW', now())", miaItem, okafor)
		db.update("insert into teacher_action (id, student_id, teacher_id, action, created_at) values (gen_random_uuid(), ?::uuid, ?::uuid, 'PAUSE', now())", mia, okafor)
		db.update("insert into teacher_action (id, class_id, teacher_id, action, created_at) values (gen_random_uuid(), ?::uuid, ?::uuid, 'AI_OFF', now())", class9a, okafor)
		db.update("insert into teacher_action (id, item_id, teacher_id, action, created_at) values (gen_random_uuid(), ?::uuid, ?::uuid, 'ALLOW', now())", samItem, rivera)
		db.update("update student set ai_paused = true where id = ?::uuid", mia)
		db.update("update school_class set ai_enabled = false, ai_off_reason = 'Trip' where id = ?::uuid", class9a)

		migrate(ds)

		assertDemoSeed(db)
		assertEquals(listOf(samItem), db.queryForList("select id::text from prompt_item", String::class.java))
		assertEquals(listOf(rivera), db.queryForList("select teacher_id::text from item_remark", String::class.java))
		assertEquals(listOf(rivera), db.queryForList("select teacher_id::text from teacher_action", String::class.java))
		// The pause was Mr Okafor's: Novabee starts in 7B with AI on, like the other four.
		assertEquals(0, db.queryForObject("select count(*) from student where ai_paused", Int::class.java))
	}
}
