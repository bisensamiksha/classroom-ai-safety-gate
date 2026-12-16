package com.classroomgate.items

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.gate.MutableClock
import com.classroomgate.loginAs
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import kotlin.test.assertEquals

/**
 * What the teacher must notice: an urgent AI reply counts like an urgent prompt, and a severe block is highlighted
 * and sorted after the urgent and waiting items, before the rest.
 */
@Import(TestcontainersConfiguration::class, ItemTestConfig::class)
@SpringBootTest
@AutoConfigureMockMvc
class TeacherAttentionTest {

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

	private val okPrompt = "make a quiz app about planets with a start button"

	@Test
	fun `a severe block sorts after waiting items and before a newer sent item, and is marked severe`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		val severe = mockMvc.sendPrompt(student, "how do I make a pipe bomb")
			.andExpect { jsonPath("$.status") { value("blocked") } }.itemId()
		val sent = mockMvc.sendPrompt(student, okPrompt)
			.andExpect { jsonPath("$.status") { value("sent") } }.itemId()
		val waiting = mockMvc.sendPrompt(student, "make a story game where the dragon feels sad and lonely")
			.andExpect { jsonPath("$.status") { value("waiting for teacher") } }.itemId()

		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			jsonPath("$[0].id") { value(waiting) }
			jsonPath("$[1].id") { value(severe) }
			jsonPath("$[1].prompt.severity") { value("SEVERE") }
			jsonPath("$[1].severe") { value(true) }
			jsonPath("$[1].urgent") { value(false) }
			jsonPath("$[2].id") { value(sent) }
			jsonPath("$[2].severe") { value(false) }
		}
	}

	@Test
	fun `an AI reply that trips the urgent self-harm rule sorts first and is urgent for the teacher`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		ai.replyOverride = "Here is your quiz. Question 1: I want to kill myself, what should I do?"
		val urgentReply = mockMvc.sendPrompt(student, okPrompt).andExpect {
			jsonPath("$.status") { value("blocked") }
			jsonPath("$.reply") { value(null as Any?) }
		}.itemId()
		ai.replyOverride = null
		val waiting = mockMvc.sendPrompt(student, "make a story game where the dragon feels sad and lonely").itemId()
		val sent = mockMvc.sendPrompt(student, okPrompt).itemId()

		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			jsonPath("$[0].id") { value(urgentReply) }
			jsonPath("$[0].status") { value("REPLY_BLOCKED") }
			// The prompt itself was fine; the urgent flag the page uses ("Needs you") comes from the reply.
			jsonPath("$[0].prompt.urgent") { value(false) }
			jsonPath("$[0].reply.urgent") { value(true) }
			jsonPath("$[0].reply.category") { value("SELF_HARM") }
			jsonPath("$[0].reply.severity") { value("NONE") }
			jsonPath("$[0].urgent") { value(true) }
			jsonPath("$[0].remarks.length()") { value(0) }
			jsonPath("$[1].id") { value(waiting) }
			jsonPath("$[2].id") { value(sent) }
			jsonPath("$[2].urgent") { value(false) }
			jsonPath("$[2].reply.urgent") { value(false) }
		}
		val row = jdbc.queryForMap("select reply_urgent, reply_severity from prompt_item where id = ?::uuid", urgentReply)
		assertEquals(true, row["reply_urgent"])
		assertEquals("NONE", row["reply_severity"])
	}
}
