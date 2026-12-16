package com.classroomgate.people

import com.classroomgate.TestcontainersConfiguration
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import kotlin.reflect.KClass
import kotlin.reflect.full.memberProperties
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Non-negotiable 1: a student is a pseudonymous username in a class.
 * Never weaken these checks to make a change pass. `nickname` is allowed: optional and teacher-set. Any other field
 * whose name ends in `name` fails (`name`, `displayName`, `legal_name`).
 */
@Import(TestcontainersConfiguration::class)
@SpringBootTest
class StudentPrivacyTest {

	@Autowired
	lateinit var jdbc: JdbcTemplate

	@Test
	fun `the student table has no personal-data column`() {
		val columns = jdbc.queryForList(
			"select column_name from information_schema.columns where table_schema = current_schema() and table_name = 'student'",
			String::class.java,
		).filterNotNull()

		assertTrue("username" in columns, "the query must see the student table, got $columns")
		assertEquals(emptyList(), personalDataNames(columns), "personal-data columns on student")
	}

	@Test
	fun `the Student entity has no personal-data property`() {
		val properties = propertyNames(Student::class)

		assertTrue("username" in properties, "the check must see the Student properties, got $properties")
		assertEquals(emptyList(), personalDataNames(properties), "personal-data properties on Student")
	}

	@Test
	fun `the check catches a personal-data field in either naming style`() {
		class WithPersonalData(val username: String, val email: String, val dateOfBirth: String, val realName: String)

		assertEquals(listOf("dateOfBirth", "email", "realName"), personalDataNames(propertyNames(WithPersonalData::class)).sorted())
		assertEquals(
			listOf("birth_date", "first_name", "home_address", "last_name", "phone"),
			personalDataNames(listOf("id", "nickname", "phone", "birth_date", "home_address", "first_name", "last_name")).sorted(),
		)
	}

	@Test
	fun `the check catches any name field except nickname and username, and the other personal-data words`() {
		class WithNames(val username: String, val nickname: String, val name: String, val displayName: String, val surname: String)

		assertEquals(listOf("displayName", "name", "surname"), personalDataNames(propertyNames(WithNames::class)).sorted())
		assertEquals(
			listOf("dob", "legal_name", "mobile", "postcode", "zip"),
			personalDataNames(listOf("id", "username", "nickname", "class_id", "legal_name", "dob", "mobile", "postcode", "zip")).sorted(),
		)
	}

	private fun propertyNames(type: KClass<*>): List<String> = type.memberProperties.map { it.name }

	/** A forbidden word anywhere in the name, or any `...name` field other than the two pseudonymous ones. */
	private fun personalDataNames(names: List<String>): List<String> =
		names.filter { name ->
			val normalized = name.lowercase().replace("_", "")
			FORBIDDEN.any { normalized.contains(it) } || (normalized.endsWith("name") && normalized !in ALLOWED_NAMES)
		}

	companion object {
		/** Matched on lower case with underscores removed, so `first_name` and `firstName` both match. */
		private val FORBIDDEN = listOf(
			"email", "birth", "phone", "address", "firstname", "lastname", "fullname", "realname",
			"surname", "dob", "mobile", "postcode", "zip",
		)

		/** The only name fields a student may have: both are pseudonymous (non-negotiable 1). */
		private val ALLOWED_NAMES = setOf("nickname", "username")
	}
}
