package com.classroomgate.auth

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.loginAs
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.util.UUID

@Import(TestcontainersConfiguration::class)
@SpringBootTest
@AutoConfigureMockMvc
class FakeLoginTest {

	@Autowired
	lateinit var mockMvc: MockMvc

	@Test
	fun `the login page lists the seed users with id, username, role and label only`() {
		mockMvc.get("/api/users").andExpect {
			status { isOk() }
			// The demo's 6 users (DemoSeedMigrationTest) and the tests' other teacher and student (SeedIds).
			jsonPath("$", hasSize<Any>(8))
			jsonPath("$[?(@.username == 'teacher-rivera')].label") { value("Ms Rivera") }
			jsonPath("$[?(@.username == 'teacher-rivera')].role") { value("TEACHER") }
			jsonPath("$[?(@.username == 'student-7f3a')].label") { value("Pixelfox") }
			jsonPath("$[?(@.username == 'student-7f3a')].role") { value("STUDENT") }
			jsonPath("$[?(@.username == 'student-1a6c')].label") { value("Ziptiger") }
			jsonPath("$[?(@.username == 'student-9e4b')].label") { value("student-9e4b") }
			jsonPath("$[0].keys()", containsInAnyOrder("id", "username", "role", "label"))
		}
	}

	@Test
	fun `a teacher logs in and me returns the role and the class ids`() {
		val session = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		mockMvc.get("/api/me") { this.session = session }.andExpect {
			status { isOk() }
			jsonPath("$.id") { value(SeedIds.TEACHER_RIVERA.toString()) }
			jsonPath("$.username") { value("teacher-rivera") }
			jsonPath("$.role") { value("TEACHER") }
			jsonPath("$.label") { value("Ms Rivera") }
			jsonPath("$.classIds", containsInAnyOrder(SeedIds.CLASS_7B.toString()))
			jsonPath("$.classId") { doesNotExist() }
		}
	}

	@Test
	fun `a student logs in and me returns the role and the class id`() {
		val session = mockMvc.loginAs(SeedIds.STUDENT_8D4E)

		mockMvc.get("/api/me") { this.session = session }.andExpect {
			status { isOk() }
			jsonPath("$.id") { value(SeedIds.STUDENT_8D4E.toString()) }
			jsonPath("$.username") { value("student-8d4e") }
			jsonPath("$.role") { value("STUDENT") }
			jsonPath("$.label") { value("Novabee") }
			jsonPath("$.classId") { value(SeedIds.CLASS_7B.toString()) }
			jsonPath("$.classIds") { doesNotExist() }
		}
	}

	@Test
	fun `an unknown user id gets 404`() {
		mockMvc.post("/api/session") {
			contentType = MediaType.APPLICATION_JSON
			content = """{"userId": "${UUID.randomUUID()}"}"""
		}.andExpect { status { isNotFound() } }
	}

	@Test
	fun `a missing user id gets 400 with the field name`() {
		mockMvc.post("/api/session") {
			contentType = MediaType.APPLICATION_JSON
			content = "{}"
		}.andExpect {
			status { isBadRequest() }
			jsonPath("$.fields", containsInAnyOrder("userId"))
		}
	}

	@Test
	fun `me without a session gets 401`() {
		mockMvc.get("/api/me").andExpect { status { isUnauthorized() } }
	}

	@Test
	fun `after logout me gets 401`() {
		val session = mockMvc.loginAs(SeedIds.STUDENT_7F3A)

		mockMvc.delete("/api/session") { this.session = session }.andExpect { status { isNoContent() } }

		mockMvc.get("/api/me") { this.session = session }.andExpect { status { isUnauthorized() } }
	}
}
