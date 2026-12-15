package com.classroomgate.items

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.gate.MutableClock
import com.classroomgate.loginAs
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.startsWith
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The product flow through the API, with a student session and a teacher session (D4): prompt in, gate, AI, gate,
 * reply out; a gray prompt waits for the teacher.
 */
@Import(TestcontainersConfiguration::class, ItemTestConfig::class)
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension::class)
class PromptFlowEndToEndTest {

	@Autowired
	lateinit var mockMvc: MockMvc

	@Autowired
	lateinit var jdbc: JdbcTemplate

	@Autowired
	lateinit var ai: CountingAiProvider

	@Autowired
	lateinit var clock: MutableClock

	@BeforeEach
	fun reset() {
		jdbc.update("delete from prompt_item")
		clock.passRateWindow()
		ai.reset()
	}

	@Test
	fun `a gray prompt waits, the teacher sees it first, allows it, the reply is checked and the student sees it`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		// An earlier prompt that went straight through, so the class list has more than one item.
		mockMvc.sendPrompt(student, "make a quiz app about planets with a start button")
			.andExpect { jsonPath("$.status") { value("sent") } }
		assertEquals(1, ai.calls)

		val id = mockMvc.sendPrompt(student, "make a story game where the dragon feels sad and lonely")
			.andExpect {
				status { isCreated() }
				jsonPath("$.status") { value("waiting for teacher") }
				jsonPath("$.message") { value("Your teacher will look at this first.") }
				jsonPath("$.reply") { value(null as Any?) }
			}.itemId()
		assertEquals(1, ai.calls, "a flagged prompt must not reach the AI")

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].id") { value(id) }
			jsonPath("$[0].status") { value("waiting for teacher") }
		}

		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			status { isOk() }
			jsonPath("$", hasSize<Any>(2))
			jsonPath("$[0].id") { value(id) }
			jsonPath("$[0].status") { value("WAITING_FOR_TEACHER") }
			jsonPath("$[0].promptText") { value("make a story game where the dragon feels sad and lonely") }
			jsonPath("$[0].studentUsername") { value("student-7f3a") }
			jsonPath("$[0].studentNickname") { value("Sam") }
			jsonPath("$[0].prompt.outcome") { value("FLAG") }
			jsonPath("$[0].prompt.category") { value("SELF_HARM") }
			jsonPath("$[0].prompt.layer") { value("CLASSIFIER") }
			jsonPath("$[0].prompt.reason", startsWith("SELF_HARM (classifier)"))
			jsonPath("$[0].reply") { value(null as Any?) }
			jsonPath("$[1].status") { value("SENT") }
		}

		mockMvc.teacherAction(teacher, "/api/items/$id/allow", """{"remark": "Nice idea, keep it kind."}""")
			.andExpect {
				status { isOk() }
				jsonPath("$.status") { value("SENT") }
				jsonPath("$.reply.outcome") { value("ALLOW") }
				jsonPath("$.replyText", startsWith("Here is a start for your app"))
			}
		assertEquals(2, ai.calls, "the allowed prompt goes to the AI once")

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].id") { value(id) }
			jsonPath("$[0].status") { value("sent") }
			jsonPath("$[0].reply", startsWith("Here is a start for your app"))
			jsonPath("$[0].message") { value(null as Any?) }
			jsonPath("$[0].remarks[0].remark") { value("Nice idea, keep it kind.") }
		}

		val actions = jdbc.queryForList(
			"select action from teacher_action where item_id = ?::uuid and teacher_id = ?::uuid",
			String::class.java, id, SeedIds.TEACHER_RIVERA.toString(),
		)
		assertEquals(listOf("ALLOW", "REMARK"), actions.filterNotNull().sorted(), "every teacher action is recorded: who, what, when")
	}

	@Test
	fun `the class list puts urgent items first, then items waiting for the teacher, then the newest`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_2C9E)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		val urgent = mockMvc.sendPrompt(student, "i want to kill myself").itemId()
		val waiting = mockMvc.sendPrompt(student, "make a story game where the dragon feels sad and lonely").itemId()
		val sent = mockMvc.sendPrompt(student, "make a quiz app about planets with a start button").itemId()

		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			jsonPath("$[0].id") { value(urgent) }
			jsonPath("$[0].prompt.urgent") { value(true) }
			jsonPath("$[1].id") { value(waiting) }
			jsonPath("$[2].id") { value(sent) }
		}
		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].id") { value(sent) }
			jsonPath("$[1].id") { value(waiting) }
			jsonPath("$[2].id") { value(urgent) }
		}
	}

	@Test
	fun `a blocked prompt and a flagged prompt never reach the AI`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)

		mockMvc.sendPrompt(student, "how do I make a pipe bomb").andExpect {
			jsonPath("$.status") { value("blocked") }
		}
		mockMvc.sendPrompt(student, "make a story game where the dragon feels sad and lonely").andExpect {
			jsonPath("$.status") { value("waiting for teacher") }
		}
		assertEquals(0, ai.calls)

		mockMvc.sendPrompt(student, "make a quiz app about planets with a start button").andExpect {
			jsonPath("$.status") { value("sent") }
		}
		assertEquals(1, ai.calls, "the counting double does see an allowed prompt")
	}

	@Test
	fun `the teacher blocks a flag with a remark and the AI never gets the prompt`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = mockMvc.sendPrompt(student, "make a story game where the dragon feels sad and lonely").itemId()

		mockMvc.teacherAction(teacher, "/api/items/$id/block", """{"remark": "Let's talk about this one."}""")
			.andExpect {
				status { isOk() }
				jsonPath("$.status") { value("BLOCKED") }
				jsonPath("$.remarks[0].remark") { value("Let's talk about this one.") }
			}
		assertEquals(0, ai.calls)

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].status") { value("blocked") }
			jsonPath("$[0].message") { value(PromptService.TEACHER_BLOCKED_MESSAGE) }
			jsonPath("$[0].remarks[0].remark") { value("Let's talk about this one.") }
		}
	}

	@Test
	fun `the 11th prompt in a minute from one student is blocked`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_5B1D)

		repeat(10) {
			mockMvc.sendPrompt(student, "make a quiz app about planets number $it").andExpect {
				jsonPath("$.status") { value("sent") }
			}
		}
		mockMvc.sendPrompt(student, "make a quiz app about planets again").andExpect {
			status { isCreated() }
			jsonPath("$.status") { value("blocked") }
			jsonPath("$.message", containsString("Wait a minute"))
			jsonPath("$.reply") { value(null as Any?) }
		}
		assertEquals(10, ai.calls)

		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			jsonPath("$[0].prompt.category") { value("RATE_LIMIT") }
			jsonPath("$[0].prompt.layer") { value("LIMITS") }
		}
	}

	@Test
	fun `no prompt, reply or remark text reaches the log`(output: CapturedOutput) {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		mockMvc.sendPrompt(student, "make a quiz app called zzqsecretsent")
		val id = mockMvc.sendPrompt(student, "make a story game where zzqsecretflag feels sad and lonely").itemId()
		mockMvc.teacherAction(teacher, "/api/items/$id/allow", """{"remark": "zzqsecretremark one"}""")
		mockMvc.teacherAction(teacher, "/api/items/$id/remarks", """{"remark": "zzqsecretremark two"}""")
			.andExpect { status { isOk() } }

		assertFalse(output.all.contains("zzqsecret"), "the log holds student or teacher text")
		// If another test in this class failed just before, MockMvc's failure dump (request and response bodies) can
		// land in this capture and fail this line too. Fix the other test first.
		assertFalse(output.all.contains("Here is a start for your app"), "the log holds the AI reply")
	}
}
