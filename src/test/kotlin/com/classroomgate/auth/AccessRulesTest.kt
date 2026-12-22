package com.classroomgate.auth

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.loginAs
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.web.server.ResponseStatusException
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@Import(TestcontainersConfiguration::class)
@SpringBootTest
@AutoConfigureMockMvc
class AccessRulesTest {

	@Autowired
	lateinit var mockMvc: MockMvc

	@Autowired
	lateinit var access: Access

	@Test
	fun `the owner sees the students of their own class`() {
		val session = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/students") { this.session = session }
			.andExpect {
				status { isOk() }
				jsonPath("$", hasSize<Any>(5))
				jsonPath("$[*].username", containsInAnyOrder("student-7f3a", "student-2c9e", "student-5b1d", "student-8d4e", "student-1a6c"))
				jsonPath("$[*].nickname", containsInAnyOrder("Pixelfox", "Starowl", "Bluecomet", "Novabee", "Ziptiger"))
			}
	}

	@Test
	fun `another teacher gets 404 for a class they do not own`() {
		val session = mockMvc.loginAs(SeedIds.TEACHER_OKAFOR)

		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/students") { this.session = session }
			.andExpect {
				status { isNotFound() }
				jsonPath("$.username") { doesNotExist() }
			}
	}

	@Test
	fun `a teacher gets the same 404 for a class that does not exist`() {
		val session = mockMvc.loginAs(SeedIds.TEACHER_OKAFOR)

		mockMvc.get("/api/classes/${UUID.randomUUID()}/students") { this.session = session }
			.andExpect { status { isNotFound() } }
	}

	@Test
	fun `a class id that is not a uuid gets 400 with the parameter name only`() {
		val session = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		mockMvc.get("/api/classes/not-a-uuid/students") { this.session = session }
			.andExpect {
				status { isBadRequest() }
				jsonPath("$.fields", containsInAnyOrder("classId"))
				content { string(not(containsString("not-a-uuid"))) }
			}
	}

	@Test
	fun `a student calling a teacher endpoint gets 403`() {
		val session = mockMvc.loginAs(SeedIds.STUDENT_7F3A)

		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/students") { this.session = session }
			.andExpect { status { isForbidden() } }
	}

	@Test
	fun `no session gets 401`() {
		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/students")
			.andExpect { status { isUnauthorized() } }
	}

	@Test
	fun `requireStudent rejects a teacher with 403 and lets a student through`() {
		val teacher = CurrentUser(SeedIds.TEACHER_RIVERA, Role.TEACHER)
		val student = CurrentUser(SeedIds.STUDENT_7F3A, Role.STUDENT)

		val rejected = assertFailsWith<ResponseStatusException> { access.requireStudent(teacher) }
		assertEquals(403, rejected.statusCode.value())
		access.requireStudent(student)
	}
}
