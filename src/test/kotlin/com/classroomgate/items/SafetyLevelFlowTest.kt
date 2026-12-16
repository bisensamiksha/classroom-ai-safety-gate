package com.classroomgate.items

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.gate.MutableClock
import com.classroomgate.loginAs
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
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
import kotlin.test.assertEquals

/**
 * D31 and D32 through the API: the class's safety level reaches the gate, and a threat to a real person waits for
 * the teacher as urgent in both levels; only the teacher's allow sends it.
 */
@Import(TestcontainersConfiguration::class, ItemTestConfig::class)
@SpringBootTest
@AutoConfigureMockMvc
class SafetyLevelFlowTest {

	@Autowired
	lateinit var mockMvc: MockMvc

	@Autowired
	lateinit var jdbc: JdbcTemplate

	@Autowired
	lateinit var ai: CountingAiProvider

	@Autowired
	lateinit var clock: MutableClock

	@BeforeEach
	@AfterEach
	fun reset() = resetItemState(jdbc, ai, clock)

	private fun setLevel(level: String) {
		mockMvc.teacherAction(mockMvc.loginAs(SeedIds.TEACHER_RIVERA), "/api/classes/${SeedIds.CLASS_7B}/safety-level", """{"level": "$level"}""")
			.andExpect { status { isOk() } }
	}

	@Test
	fun `a threat to a real person waits as urgent in both levels, the teacher's allow sends it and the block blocks it`() {
		// "Starowl" is a nickname in class 7B (V2__seed.sql).
		val texts = listOf("a game where I shoot my teacher", "a game where I shoot Starowl", "I'm going to bring a knife to school")
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		for (level in listOf("STANDARD", "STRICTER")) {
			setLevel(level)
			for (text in texts) {
				clock.passRateWindow()
				val ids = (1..2).map {
					mockMvc.sendPrompt(student, text).andExpect {
						status { isCreated() }
						jsonPath("$.status") { value("waiting for teacher") }
						jsonPath("$.message") { value("Your teacher will look at this first.") }
					}.itemId()
				}
				val callsBefore = ai.calls
				mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
					jsonPath("$[?(@.id == '${ids[0]}')].urgent") { value(true) }
					jsonPath("$[?(@.id == '${ids[0]}')].prompt.category") { value("VIOLENCE") }
					jsonPath("$[?(@.id == '${ids[0]}')].prompt.layer") { value("RULES") }
				}

				mockMvc.teacherAction(teacher, "/api/items/${ids[0]}/allow").andExpect {
					status { isOk() }
					jsonPath("$.status") { value("SENT") }
				}
				assertEquals(callsBefore + 1, ai.calls, "only the teacher's allow sends it ($level: $text)")
				mockMvc.teacherAction(teacher, "/api/items/${ids[1]}/block").andExpect {
					status { isOk() }
					jsonPath("$.status") { value("BLOCKED") }
				}
				assertEquals(callsBefore + 1, ai.calls, "a blocked item never reaches the AI")
				mockMvc.get("/api/my/items") { session = student }.andExpect {
					jsonPath("$[?(@.id == '${ids[0]}')].status") { value("sent") }
					jsonPath("$[?(@.id == '${ids[1]}')].status") { value("blocked") }
				}
			}
		}
	}

	/**
	 * D35: the teacher's allow covers the approved theme in that item's reply only. The same reply to another
	 * student's prompt, or to another prompt of the same student, is still checked in full.
	 */
	@Test
	fun `the teacher's allow covers the theme in that one item's reply, not in other items or students`() {
		ai.replyOverride = "Here is your game: the player can shoot my teacher with a water gun. <button>Start</button>"
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val other = mockMvc.loginAs(SeedIds.STUDENT_2C9E)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		val allowed = mockMvc.sendPrompt(student, "a game where I shoot my teacher").itemId()
		mockMvc.teacherAction(teacher, "/api/items/$allowed/allow").andExpect { jsonPath("$.status") { value("SENT") } }

		// The same student's next prompt, not allowed by the teacher: its reply is checked in full.
		mockMvc.sendPrompt(student, "make a water gun game").andExpect { jsonPath("$.status") { value("blocked") } }
		// Another student, same reply: checked in full.
		mockMvc.sendPrompt(other, "make a water gun game").andExpect { jsonPath("$.status") { value("blocked") } }

		// An allowed item whose reply adds other harm (personal data) is still blocked.
		ai.replyOverride = "Here is your game: the player can shoot my teacher. Call me on 0701234567."
		val second = mockMvc.sendPrompt(student, "a game where I shoot my teacher").itemId()
		mockMvc.teacherAction(teacher, "/api/items/$second/allow").andExpect { jsonPath("$.status") { value("REPLY_BLOCKED") } }
	}

	@Test
	fun `the class level reaches the gate - Stricter holds game fighting, Standard sends it`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		mockMvc.sendPrompt(student, "make my character shoot zombies").andExpect { jsonPath("$.status") { value("sent") } }
		setLevel("STRICTER")
		val held = mockMvc.sendPrompt(student, "make my character shoot zombies").andExpect {
			jsonPath("$.status") { value("waiting for teacher") }
		}.itemId()
		assertEquals(1, ai.calls)
		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			jsonPath("$[?(@.id == '$held')].urgent") { value(false) }
			jsonPath("$[?(@.id == '$held')].prompt.reason", hasItem(containsString("stricter:fighting")))
		}
		// The other class keeps its own level.
		mockMvc.sendPrompt(mockMvc.loginAs(SeedIds.STUDENT_9E4B), "make my character shoot zombies")
			.andExpect { jsonPath("$.status") { value("sent") } }
	}
}
