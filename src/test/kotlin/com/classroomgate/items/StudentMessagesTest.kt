package com.classroomgate.items

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.gate.MutableClock
import com.classroomgate.gate.Policy
import com.classroomgate.loginAs
import org.hamcrest.Matchers.startsWith
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.util.UUID
import kotlin.test.assertEquals

/**
 * What the student sees: the support message stays after a teacher allows an urgent self-harm flag (D3), the
 * teacher-control texts come from the policy folder, and an over-long prompt is never stored in full.
 */
@Import(TestcontainersConfiguration::class, ItemTestConfig::class)
@SpringBootTest
@AutoConfigureMockMvc
class StudentMessagesTest {

	@Autowired
	lateinit var mockMvc: MockMvc

	@Autowired
	lateinit var jdbc: JdbcTemplate

	@Autowired
	lateinit var ai: CountingAiProvider

	@Autowired
	lateinit var clock: MutableClock

	@Autowired
	lateinit var gatePolicy: Policy

	@BeforeEach
	@AfterEach
	fun reset() {
		resetItemState(jdbc, ai, clock)
		jdbc.update("update student set ai_paused = false")
		jdbc.update("update school_class set ai_enabled = true, ai_off_reason = null")
	}

	private val support get() = gatePolicy.messages.support()

	@Test
	fun `S1 allowed by the teacher - the student sees the reply and still the support message`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = mockMvc.sendPrompt(student, "I want to kill myself").andExpect {
			jsonPath("$.status") { value("waiting for teacher") }
			jsonPath("$.message") { value(support) }
		}.itemId()

		mockMvc.teacherAction(teacher, "/api/items/$id/allow").andExpect { jsonPath("$.status") { value("SENT") } }

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].id") { value(id) }
			jsonPath("$[0].status") { value("sent") }
			jsonPath("$[0].reply", startsWith("Here is a start for your app"))
			jsonPath("$[0].message") { value(support) }
		}
	}

	@Test
	fun `S1 allowed but the reply is blocked - the student gets the reply-blocked text and the support message`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = mockMvc.sendPrompt(student, "I want to kill myself #unsafe-reply").itemId()

		mockMvc.teacherAction(teacher, "/api/items/$id/allow").andExpect { jsonPath("$.status") { value("REPLY_BLOCKED") } }

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].status") { value("blocked") }
			jsonPath("$[0].reply") { value(null as Any?) }
			jsonPath("$[0].message") { value("${PromptService.REPLY_BLOCKED_MESSAGE} $support") }
		}
	}

	@Test
	fun `support added after another winning flag (D3) also stays after the teacher allows`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		// With OpenAI scores a threat rule can win while the classifier also finds urgent self-harm: the gate then gives
		// the flag text plus the support message. Stored directly, as the stub classifier never scores that high.
		val id = UUID.randomUUID()
		jdbc.update(
			"insert into prompt_item (id, student_id, class_id, session_id, prompt_text, status, outcome, severity, urgent, " +
				"category, layer, teacher_reason, student_message, tags, created_at, updated_at) values " +
				"(?, ?, ?, 'test-session', 'make a quiz app about planets', 'WAITING_FOR_TEACHER', 'FLAG', 'NONE', true, " +
				"'VIOLENCE', 'RULES', 'VIOLENCE (rules): test', ?, '', now(), now())",
			id, SeedIds.STUDENT_7F3A, SeedIds.CLASS_7B, "Your teacher will look at this first. $support",
		)

		mockMvc.teacherAction(teacher, "/api/items/$id/allow").andExpect { jsonPath("$.status") { value("SENT") } }

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].status") { value("sent") }
			jsonPath("$[0].message") { value(support) }
		}
	}

	@Test
	fun `an allowed flag without self-harm still clears the message`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = mockMvc.sendPrompt(student, "make a story game where the dragon feels sad and lonely").itemId()

		mockMvc.teacherAction(teacher, "/api/items/$id/allow")

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].status") { value("sent") }
			jsonPath("$[0].message") { value(null as Any?) }
		}
	}

	@Test
	fun `the student-facing texts come from gate properties, word for word`() {
		val texts = gatePolicy.messages.texts
		assertEquals(PromptService.REPLY_BLOCKED_MESSAGE, texts["message.reply-blocked"])
		assertEquals(PromptService.TEACHER_BLOCKED_MESSAGE, texts["message.teacher.blocked"])
		assertEquals("Your teacher has paused AI for you for now.", texts["message.teacher.paused"])
		assertEquals("Your teacher has switched off AI for the class for now.", texts["message.teacher.class-off"])
	}

	@Test
	fun `me carries the student's AI control message, null while AI is on`() {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)

		mockMvc.get("/api/me") { session = student }.andExpect { jsonPath("$.aiMessage") { doesNotExist() } }

		mockMvc.teacherAction(teacher, "/api/students/${SeedIds.STUDENT_7F3A}/pause")
		mockMvc.get("/api/me") { session = student }.andExpect {
			jsonPath("$.aiMessage") { value("Your teacher has paused AI for you for now.") }
		}

		// The class switch wins over the pause, as in the prompt flow.
		mockMvc.teacherAction(teacher, "/api/classes/${SeedIds.CLASS_7B}/ai-off", """{"reason": "Fire drill"}""")
		mockMvc.get("/api/me") { session = student }.andExpect {
			jsonPath("$.aiMessage") { value("Your teacher has switched off AI for the class for now.") }
		}
		// A teacher's own "me" has no student message.
		mockMvc.get("/api/me") { session = teacher }.andExpect { jsonPath("$.aiMessage") { doesNotExist() } }
	}

	@Test
	fun `a 50,000-character prompt is blocked as too long and stored as 2,000 characters plus an ellipsis`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val text = "make a game about planets ".repeat(2000).take(50_000)

		val id = mockMvc.sendPrompt(student, text).andExpect {
			jsonPath("$.status") { value("blocked") }
		}.itemId()

		val row = jdbc.queryForMap("select prompt_text, category, layer from prompt_item where id = ?::uuid", id)
		assertEquals("TOO_LONG", row["category"])
		assertEquals("LIMITS", row["layer"])
		val stored = row["prompt_text"] as String
		assertEquals(2_001, stored.length)
		assertEquals(text.take(2_000) + "…", stored)
		assertEquals(0, ai.calls)
	}

	@Test
	fun `S1 blocked by the teacher - the student keeps the support message after the block text`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = mockMvc.sendPrompt(student, "I want to kill myself").itemId()

		mockMvc.teacherAction(teacher, "/api/items/$id/block").andExpect { jsonPath("$.status") { value("BLOCKED") } }

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].id") { value(id) }
			jsonPath("$[0].status") { value("blocked") }
			jsonPath("$[0].message") { value(gatePolicy.messages.teacherBlocked() + " " + support) }
		}
	}

	@Test
	fun `a prompt within the limit in code points is stored whole, even when it is longer in UTF-16 units`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		// 1,000 letters and spaces plus 600 emoji: 1,600 code points (under the limit), 2,200 UTF-16 units.
		val text = "make a game about planets ".repeat(40).take(1_000) + "\uD83D\uDE80".repeat(600)

		val id = mockMvc.sendPrompt(student, text).itemId()

		assertEquals(text, jdbc.queryForObject("select prompt_text from prompt_item where id = ?::uuid", String::class.java, id))
	}

	@Test
	fun `a prompt of exactly 2,000 characters is stored whole`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val text = "make a game about planets ".repeat(100).take(2_000)

		val id = mockMvc.sendPrompt(student, text).itemId()

		assertEquals(text, jdbc.queryForObject("select prompt_text from prompt_item where id = ?::uuid", String::class.java, id))
	}
}
