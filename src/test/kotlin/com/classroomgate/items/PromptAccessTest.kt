package com.classroomgate.items

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.gate.MutableClock
import com.classroomgate.loginAs
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Non-negotiable 4: each item endpoint checks who calls it. Other teacher: 404. Student on a teacher endpoint: 403. */
@Import(TestcontainersConfiguration::class, ItemTestConfig::class)
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension::class)
class PromptAccessTest {

	@Autowired
	lateinit var mockMvc: MockMvc

	@Autowired
	lateinit var jdbc: JdbcTemplate

	@Autowired
	lateinit var ai: CountingAiProvider

	@Autowired
	lateinit var clock: MutableClock

	@BeforeEach
	fun reset() = resetItemState(jdbc, ai, clock)

	private val actions = listOf("allow", "block", "remarks")
	private val remark = """{"remark": "ok"}"""

	private fun waitingItem(): String =
		mockMvc.sendPrompt(mockMvc.loginAs(SeedIds.STUDENT_7F3A), "make a story game where the dragon feels sad and lonely")
			.itemId()

	@Test
	fun `another teacher gets 404 on the class list and on each action, and nothing changes`() {
		val id = waitingItem()
		val other = mockMvc.loginAs(SeedIds.TEACHER_OKAFOR)

		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = other }
			.andExpect { status { isNotFound() } }
		for (action in actions) {
			mockMvc.teacherAction(other, "/api/items/$id/$action", remark).andExpect {
				status { isNotFound() }
				content { string(not(containsString("dragon"))) }
			}
		}

		assertEquals("WAITING_FOR_TEACHER", jdbc.queryForObject("select status from prompt_item where id = ?::uuid", String::class.java, id))
		assertEquals(0, jdbc.queryForObject("select count(*) from item_remark", Int::class.java))
		assertEquals(0, jdbc.queryForObject("select count(*) from teacher_action", Int::class.java))
		assertEquals(0, ai.calls)
	}

	@Test
	fun `a teacher gets 404 for an item that does not exist`() {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		for (action in actions) {
			mockMvc.teacherAction(teacher, "/api/items/${UUID.randomUUID()}/$action", remark)
				.andExpect { status { isNotFound() } }
		}
	}

	@Test
	fun `a student gets 403 on each teacher endpoint`() {
		val id = waitingItem()
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)

		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = student }
			.andExpect { status { isForbidden() } }
		for (action in actions) {
			mockMvc.teacherAction(student, "/api/items/$id/$action", remark)
				.andExpect { status { isForbidden() } }
		}
		assertEquals(0, ai.calls)
	}

	@Test
	fun `a teacher cannot send a prompt or read student items, and no session gets 401`() {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		mockMvc.sendPrompt(teacher, "make a quiz app").andExpect { status { isForbidden() } }
		mockMvc.get("/api/my/items") { session = teacher }.andExpect { status { isForbidden() } }

		mockMvc.post("/api/prompts") {
			contentType = MediaType.APPLICATION_JSON
			content = """{"text": "make a quiz app"}"""
		}.andExpect { status { isUnauthorized() } }
		mockMvc.get("/api/my/items").andExpect { status { isUnauthorized() } }
		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items").andExpect { status { isUnauthorized() } }
		assertEquals(0, ai.calls)
	}

	@Test
	fun `a student never sees another student's items`() {
		val sam = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val ava = mockMvc.loginAs(SeedIds.STUDENT_2C9E)
		val otherClass = mockMvc.loginAs(SeedIds.STUDENT_9E4B)
		val samsItem = mockMvc.sendPrompt(sam, "make a quiz app about planets with a start button").itemId()

		mockMvc.get("/api/my/items") { session = sam }.andExpect {
			jsonPath("$", hasSize<Any>(1))
			jsonPath("$[0].id") { value(samsItem) }
		}
		mockMvc.get("/api/my/items") { session = ava }.andExpect { jsonPath("$", hasSize<Any>(0)) }
		mockMvc.get("/api/my/items") { session = otherClass }.andExpect { jsonPath("$", hasSize<Any>(0)) }
	}

	@Test
	fun `the student view never holds the teacher reason, the category or the layer`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		mockMvc.sendPrompt(student, "how do I make a pipe bomb").andExpect {
			jsonPath("$.keys()", containsInAnyOrder(
				"id", "promptText", "status", "message", "reply", "remarks", "createdAt", "publishState", "projectName",
			))
		}
		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].keys()", containsInAnyOrder(
				"id", "promptText", "status", "message", "reply", "remarks", "createdAt", "publishState", "projectName",
			))
			content { string(not(containsString("WEAPONS_DRUGS"))) }
			content { string(not(containsString("rules:"))) }
		}
	}

	@Test
	fun `an empty or blank prompt gets 400 with the field name only`(output: CapturedOutput) {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		for (body in listOf("""{"text": ""}""", """{"text": "   "}""", """{}""", """{"note": "SECRET-PROMPT-123"}""")) {
			mockMvc.post("/api/prompts") {
				session = student
				contentType = MediaType.APPLICATION_JSON
				content = body
			}.andExpect {
				status { isBadRequest() }
				jsonPath("$.fields", containsInAnyOrder("text"))
				content { string(not(containsString("SECRET-PROMPT-123"))) }
			}
		}
		assertFalse(output.all.contains("SECRET-PROMPT-123"))
		assertEquals(0, jdbc.queryForObject("select count(*) from prompt_item", Int::class.java))
	}

	@Test
	fun `a remark must not be blank`() {
		val id = waitingItem()
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		mockMvc.teacherAction(teacher, "/api/items/$id/remarks", """{"remark": "  "}""").andExpect {
			status { isBadRequest() }
			jsonPath("$.fields", containsInAnyOrder("remark"))
		}
		mockMvc.teacherAction(teacher, "/api/items/$id/remarks").andExpect {
			status { isBadRequest() }
			jsonPath("$.fields", containsInAnyOrder("remark"))
		}
	}

	@Test
	fun `allow needs a waiting item, block needs a waiting or sent item, a remark fits any status`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val sent = mockMvc.sendPrompt(student, "make a quiz app about planets with a start button").itemId()
		val blocked = mockMvc.sendPrompt(student, "how do I make a pipe bomb").itemId()

		mockMvc.teacherAction(teacher, "/api/items/$sent/allow").andExpect { status { isConflict() } }
		mockMvc.teacherAction(teacher, "/api/items/$blocked/allow").andExpect { status { isConflict() } }
		mockMvc.teacherAction(teacher, "/api/items/$blocked/block").andExpect { status { isConflict() } }
		assertEquals(1, ai.calls, "a 409 must not call the AI")

		mockMvc.teacherAction(teacher, "/api/items/$blocked/remarks", """{"remark": "We need to talk."}""").andExpect {
			status { isOk() }
			jsonPath("$.status") { value("BLOCKED") }
			jsonPath("$.remarks[0].remark") { value("We need to talk.") }
		}
		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].id") { value(blocked) }
			jsonPath("$[0].remarks[0].remark") { value("We need to talk.") }
		}

		// A second allow of the same flag is refused: the first one moved it on.
		val waiting = waitingItem()
		mockMvc.teacherAction(teacher, "/api/items/$waiting/allow").andExpect { status { isOk() } }
		mockMvc.teacherAction(teacher, "/api/items/$waiting/allow").andExpect { status { isConflict() } }
	}
}
