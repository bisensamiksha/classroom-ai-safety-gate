package com.classroomgate.items

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.ai.FakeAiProvider
import com.classroomgate.gate.MutableClock
import com.classroomgate.loginAs
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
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

/** Non-negotiable 3: every AI reply goes through the gate; a blocked reply never reaches the student. */
@Import(TestcontainersConfiguration::class, ItemTestConfig::class)
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension::class)
class ReplyCheckFlowTest {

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
	fun `an unsafe reply is blocked - the student sees no reply, the teacher sees the reply and the reason`(output: CapturedOutput) {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		val id = mockMvc.sendPrompt(student, "make a chat app for my friends #unsafe-reply").andExpect {
			status { isCreated() }
			jsonPath("$.status") { value("blocked") }
			jsonPath("$.reply") { value(null as Any?) }
			jsonPath("$.message") { value(PromptService.REPLY_BLOCKED_MESSAGE) }
		}.itemId()
		assertEquals(1, ai.calls)

		val mine = mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].id") { value(id) }
			jsonPath("$[0].status") { value("blocked") }
			jsonPath("$[0].reply") { value(null as Any?) }
		}.andReturn().response.contentAsString
		assertFalse(mine.contains(FakeAiProvider.UNSAFE_LINE), "the student must never get a blocked reply")
		assertFalse(mine.contains("SEXUAL"), "the student must never see the category")

		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			jsonPath("$[0].status") { value("REPLY_BLOCKED") }
			jsonPath("$[0].prompt.outcome") { value("ALLOW") }
			jsonPath("$[0].replyText", containsString(FakeAiProvider.UNSAFE_LINE))
			jsonPath("$[0].reply.outcome") { value("BLOCK") }
			jsonPath("$[0].reply.category") { value("SEXUAL") }
			jsonPath("$[0].reply.layer") { value("RULES") }
			jsonPath("$[0].reply.reason", startsWith("SEXUAL (rules)"))
		}

		assertFalse(output.all.contains(FakeAiProvider.UNSAFE_LINE), "the log holds the AI reply")
	}

	@Test
	fun `an allowed flag still gets its reply checked`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = mockMvc.sendPrompt(student, "make a story game where the dragon feels sad and lonely #unsafe-reply")
			.andExpect { jsonPath("$.status") { value("waiting for teacher") } }
			.itemId()

		mockMvc.teacherAction(teacher, "/api/items/$id/allow").andExpect {
			status { isOk() }
			jsonPath("$.status") { value("REPLY_BLOCKED") }
			jsonPath("$.reply.category") { value("SEXUAL") }
		}

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].status") { value("blocked") }
			jsonPath("$[0].reply") { value(null as Any?) }
			content { string(not(containsString(FakeAiProvider.UNSAFE_LINE))) }
		}
	}

	@Test
	fun `the teacher can block a sent item, and the student then no longer sees its reply`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = mockMvc.sendPrompt(student, "make a quiz app about planets with a start button")
			.andExpect { jsonPath("$.status") { value("sent") } }
			.itemId()

		mockMvc.teacherAction(teacher, "/api/items/$id/block").andExpect {
			status { isOk() }
			jsonPath("$.status") { value("BLOCKED") }
		}

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].status") { value("blocked") }
			jsonPath("$[0].reply") { value(null as Any?) }
		}
	}
}
