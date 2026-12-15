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
import kotlin.test.assertTrue
import kotlin.time.measureTime
import kotlin.time.Duration.Companion.seconds

/** Fail closed (D3): an AI that is slow or throws gives a blocked item, never an unchecked reply. */
@Import(TestcontainersConfiguration::class, ItemTestConfig::class)
@SpringBootTest
@AutoConfigureMockMvc
class AiFailureTest {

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
	fun `a slow AI reply is cut off at the time limit and the item is blocked with layer ERROR`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)

		val took = measureTime {
			mockMvc.sendPrompt(student, "make a quiz app about planets #slow-reply").andExpect {
				status { isCreated() }
				jsonPath("$.status") { value("blocked") }
				jsonPath("$.message") { value("Something went wrong, so this was not sent. Please try again or ask your teacher.") }
				jsonPath("$.reply") { value(null as Any?) }
			}
		}
		assertTrue(took < 5.seconds, "the 3-second AI limit did not cut the 5-second reply off (took $took)")

		assertBlockedWithError("TimeoutException")
	}

	@Test
	fun `an AI error gives a blocked item with layer ERROR`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)

		mockMvc.sendPrompt(student, "make a quiz app about planets #error-reply").andExpect {
			status { isCreated() }
			jsonPath("$.status") { value("blocked") }
			jsonPath("$.message") { value("Something went wrong, so this was not sent. Please try again or ask your teacher.") }
			jsonPath("$.reply") { value(null as Any?) }
		}

		assertBlockedWithError("IllegalStateException")
	}

	@Test
	fun `an AI error after the teacher allows a flag also gives a blocked item`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = mockMvc.sendPrompt(student, "make a story game where the dragon feels sad and lonely #error-reply").itemId()

		mockMvc.teacherAction(teacher, "/api/items/$id/allow").andExpect {
			status { isOk() }
			jsonPath("$.status") { value("BLOCKED") }
			jsonPath("$.reply.layer") { value("ERROR") }
		}
	}

	private fun assertBlockedWithError(type: String) {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			jsonPath("$[0].status") { value("BLOCKED") }
			jsonPath("$[0].replyText") { value(null as Any?) }
			jsonPath("$[0].reply.outcome") { value("BLOCK") }
			jsonPath("$[0].reply.category") { value("GATE_ERROR") }
			jsonPath("$[0].reply.layer") { value("ERROR") }
			jsonPath("$[0].reply.reason") { value("GATE_ERROR (error): error:ai:$type") }
		}
	}
}
