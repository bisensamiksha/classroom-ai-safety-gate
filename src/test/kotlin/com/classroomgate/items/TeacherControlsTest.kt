package com.classroomgate.items

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.gate.MutableClock
import com.classroomgate.loginAs
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.AfterEach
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
import org.springframework.mock.web.MockHttpSession
import org.springframework.test.web.servlet.MockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The teacher controls: pause one student's AI, switch AI off for the class with a reason. */
@Import(TestcontainersConfiguration::class, ItemTestConfig::class)
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension::class)
class TeacherControlsTest {

	@Autowired
	lateinit var mockMvc: MockMvc

	@Autowired
	lateinit var jdbc: JdbcTemplate

	@Autowired
	lateinit var ai: CountingAiProvider

	@Autowired
	lateinit var clock: MutableClock

	private val okPrompt = "make a quiz app about planets with a start button"
	private val pauseMessage = "Your teacher has paused AI for you for now."
	private val classMessage = "Your teacher has switched off AI for the class for now."

	@BeforeEach
	@AfterEach
	fun reset() {
		resetItemState(jdbc, ai, clock)
		jdbc.update("delete from teacher_action")
		jdbc.update("update student set ai_paused = false")
		jdbc.update("update school_class set ai_enabled = true, ai_off_reason = null, safety_level = 'STANDARD'")
	}

	private fun safetyLevel(session: MockHttpSession?, classId: UUID, body: String) =
		if (session == null) {
			mockMvc.post("/api/classes/$classId/safety-level") {
				contentType = MediaType.APPLICATION_JSON
				content = body
			}
		} else {
			mockMvc.teacherAction(session, "/api/classes/$classId/safety-level", body)
		}

	private fun levelOf(classId: UUID): String =
		jdbc.queryForObject("select safety_level from school_class where id = ?", String::class.java, classId)!!

	private fun pause(session: MockHttpSession, student: UUID, what: String = "pause") =
		mockMvc.teacherAction(session, "/api/students/$student/$what")

	private fun aiOff(session: MockHttpSession, classId: UUID, body: String = """{"reason": "Fire drill"}""") =
		mockMvc.teacherAction(session, "/api/classes/$classId/ai-off", body)

	@Test
	fun `a paused student's prompt is stored as blocked with the pause message and never reaches the AI, unpause restores`() {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)

		pause(teacher, SeedIds.STUDENT_7F3A).andExpect { status { isOk() } }
		mockMvc.sendPrompt(student, okPrompt).andExpect {
			status { isCreated() }
			jsonPath("$.status") { value("blocked") }
			jsonPath("$.message") { value(pauseMessage) }
		}
		assertEquals(0, ai.calls)
		val row = jdbc.queryForMap("select status, outcome, severity, urgent, category, layer, teacher_reason from prompt_item")
		assertEquals("BLOCKED", row["status"])
		assertEquals("BLOCK", row["outcome"])
		assertEquals("NONE", row["severity"])
		assertEquals(false, row["urgent"])
		assertEquals("TEACHER_CONTROL", row["category"])
		assertEquals("TEACHER", row["layer"])
		assertEquals("paused by teacher", row["teacher_reason"])

		// Another student in the class is not affected.
		mockMvc.sendPrompt(mockMvc.loginAs(SeedIds.STUDENT_2C9E), okPrompt).andExpect { jsonPath("$.status") { value("sent") } }

		pause(teacher, SeedIds.STUDENT_7F3A, "unpause").andExpect { status { isOk() } }
		mockMvc.sendPrompt(student, okPrompt).andExpect { jsonPath("$.status") { value("sent") } }
	}

	@Test
	fun `with AI off for the class every student is blocked with the class message, AI on restores it`() {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)

		aiOff(teacher, SeedIds.CLASS_7B).andExpect { status { isOk() } }
		for (id in listOf(SeedIds.STUDENT_7F3A, SeedIds.STUDENT_2C9E, SeedIds.STUDENT_5B1D, SeedIds.STUDENT_8D4E, SeedIds.STUDENT_1A6C)) {
			mockMvc.sendPrompt(mockMvc.loginAs(id), okPrompt).andExpect {
				jsonPath("$.status") { value("blocked") }
				jsonPath("$.message") { value(classMessage) }
			}
		}
		assertEquals(0, ai.calls)
		assertEquals(5, jdbc.queryForObject("select count(*) from prompt_item where teacher_reason = 'AI off for the class' and layer = 'TEACHER'", Int::class.java))
		// The other class is not affected.
		mockMvc.sendPrompt(mockMvc.loginAs(SeedIds.STUDENT_9E4B), okPrompt).andExpect { jsonPath("$.status") { value("sent") } }

		mockMvc.teacherAction(teacher, "/api/classes/${SeedIds.CLASS_7B}/ai-on").andExpect { status { isOk() } }
		mockMvc.sendPrompt(mockMvc.loginAs(SeedIds.STUDENT_7F3A), okPrompt).andExpect { jsonPath("$.status") { value("sent") } }
	}

	@Test
	fun `a blank or missing reason gives 400 with the field name only and AI stays on`(output: CapturedOutput) {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		for (body in listOf("""{"reason": ""}""", """{"reason": "   "}""", """{}""", """{"note": "SECRET-NOTE-1"}""")) {
			aiOff(teacher, SeedIds.CLASS_7B, body).andExpect {
				status { isBadRequest() }
				jsonPath("$.fields", containsInAnyOrder("reason"))
				content { string(not(containsString("SECRET-NOTE-1"))) }
			}
		}
		assertFalse(output.all.contains("SECRET-NOTE-1"))
		assertEquals(true, jdbc.queryForObject("select ai_enabled from school_class where id = ?", Boolean::class.java, SeedIds.CLASS_7B))
		assertEquals(0, jdbc.queryForObject("select count(*) from teacher_action", Int::class.java))
	}

	@Test
	fun `another teacher gets 404 and a student gets 403 on all four endpoints, and nothing changes`() {
		val other = mockMvc.loginAs(SeedIds.TEACHER_OKAFOR)
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		for ((who, check) in listOf<Pair<MockHttpSession, Int>>(other to 404, student to 403)) {
			for (what in listOf("pause", "unpause")) {
				pause(who, SeedIds.STUDENT_7F3A, what).andExpect { status { isEqualTo(check) } }
			}
			aiOff(who, SeedIds.CLASS_7B).andExpect { status { isEqualTo(check) } }
			mockMvc.teacherAction(who, "/api/classes/${SeedIds.CLASS_7B}/ai-on").andExpect { status { isEqualTo(check) } }
		}
		// A student id that does not exist looks the same to a teacher as one in another teacher's class.
		pause(other, UUID.randomUUID()).andExpect { status { isNotFound() } }
		assertEquals(0, jdbc.queryForObject("select count(*) from student where ai_paused", Int::class.java))
		assertEquals(0, jdbc.queryForObject("select count(*) from school_class where not ai_enabled", Int::class.java))
		assertEquals(0, jdbc.queryForObject("select count(*) from teacher_action", Int::class.java))
	}

	@Test
	fun `a teacher allow on a waiting item is 409 while the student is paused or the class has AI off`() {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val waiting = mockMvc.sendPrompt(student, "make a story game where the dragon feels sad and lonely").itemId()

		pause(teacher, SeedIds.STUDENT_7F3A)
		mockMvc.teacherAction(teacher, "/api/items/$waiting/allow").andExpect { status { isConflict() } }
		pause(teacher, SeedIds.STUDENT_7F3A, "unpause")
		aiOff(teacher, SeedIds.CLASS_7B)
		mockMvc.teacherAction(teacher, "/api/items/$waiting/allow").andExpect { status { isConflict() } }
		assertEquals(0, ai.calls)
		assertEquals("WAITING_FOR_TEACHER", jdbc.queryForObject("select status from prompt_item where id = ?::uuid", String::class.java, waiting))

		mockMvc.teacherAction(teacher, "/api/classes/${SeedIds.CLASS_7B}/ai-on")
		mockMvc.teacherAction(teacher, "/api/items/$waiting/allow").andExpect { status { isOk() } }
	}

	@Test
	fun `the actions are recorded without the reason text in the log, and the teacher sees the blocked items`(output: CapturedOutput) {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		aiOff(teacher, SeedIds.CLASS_7B, """{"reason": "SECRET-REASON-77"}""")
		mockMvc.teacherAction(teacher, "/api/classes/${SeedIds.CLASS_7B}/ai-on")
		pause(teacher, SeedIds.STUDENT_7F3A)
		pause(teacher, SeedIds.STUDENT_7F3A, "unpause")
		assertEquals(
			listOf("AI_OFF", "AI_ON", "PAUSE", "UNPAUSE"),
			jdbc.queryForList("select action from teacher_action order by action", String::class.java),
		)
		assertEquals(4, jdbc.queryForObject("select count(*) from teacher_action where item_id is null and class_id is not null", Int::class.java))
		assertEquals(2, jdbc.queryForObject("select count(*) from teacher_action where student_id is not null", Int::class.java))
		assertFalse(output.all.contains("SECRET-REASON-77"))

		pause(teacher, SeedIds.STUDENT_5B1D)
		mockMvc.sendPrompt(mockMvc.loginAs(SeedIds.STUDENT_5B1D), okPrompt)
		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			jsonPath("$[0].status") { value("BLOCKED") }
			jsonPath("$[0].prompt.category") { value("TEACHER_CONTROL") }
			jsonPath("$[0].prompt.layer") { value("TEACHER") }
			jsonPath("$[0].prompt.reason") { value("paused by teacher") }
		}
	}

	@Test
	fun `me and the class students show the controls`() {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		mockMvc.get("/api/me") { session = student }.andExpect {
			jsonPath("$.aiPaused") { value(false) }
			jsonPath("$.classAiEnabled") { value(true) }
		}
		mockMvc.get("/api/me") { session = teacher }.andExpect {
			jsonPath("$.classes[0].aiEnabled") { value(true) }
			jsonPath("$.classes[0].aiOffReason") { value(null) }
		}

		pause(teacher, SeedIds.STUDENT_7F3A)
		aiOff(teacher, SeedIds.CLASS_7B, """{"reason": "Fire drill"}""")
		mockMvc.get("/api/me") { session = student }.andExpect {
			jsonPath("$.aiPaused") { value(true) }
			jsonPath("$.classAiEnabled") { value(false) }
		}
		mockMvc.get("/api/me") { session = teacher }.andExpect {
			jsonPath("$.classes[0].aiEnabled") { value(false) }
			jsonPath("$.classes[0].aiOffReason") { value("Fire drill") }
		}
		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/students") { session = teacher }.andExpect {
			jsonPath("$[?(@.username == 'student-7f3a')].aiPaused") { value(true) }
			jsonPath("$[?(@.username == 'student-2c9e')].aiPaused") { value(false) }
		}
	}

	@Test
	fun `the owner sets the safety level, it is recorded, and the class state shows it (D31)`() {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		mockMvc.get("/api/me") { session = teacher }.andExpect { jsonPath("$.classes[0].safetyLevel") { value("STANDARD") } }

		safetyLevel(teacher, SeedIds.CLASS_7B, """{"level": "STRICTER"}""").andExpect {
			status { isOk() }
			jsonPath("$.classId") { value(SeedIds.CLASS_7B.toString()) }
			jsonPath("$.safetyLevel") { value("STRICTER") }
			jsonPath("$.aiEnabled") { value(true) }
		}
		assertEquals("STRICTER", levelOf(SeedIds.CLASS_7B))
		assertEquals("STANDARD", levelOf(SeedIds.CLASS_9A))
		mockMvc.get("/api/me") { session = teacher }.andExpect { jsonPath("$.classes[0].safetyLevel") { value("STRICTER") } }
		val action = jdbc.queryForMap("select action, class_id, item_id, student_id, teacher_id from teacher_action")
		assertEquals("SAFETY_LEVEL", action["action"])
		assertEquals(SeedIds.CLASS_7B, action["class_id"])
		assertEquals(null, action["item_id"])
		assertEquals(null, action["student_id"])
		assertEquals(SeedIds.TEACHER_RIVERA, action["teacher_id"])

		safetyLevel(teacher, SeedIds.CLASS_7B, """{"level": "STANDARD"}""").andExpect {
			status { isOk() }
			jsonPath("$.safetyLevel") { value("STANDARD") }
		}
		assertEquals("STANDARD", levelOf(SeedIds.CLASS_7B))
		// The AI switch answers with the level too, so the page never loses it.
		aiOff(teacher, SeedIds.CLASS_7B).andExpect { jsonPath("$.safetyLevel") { value("STANDARD") } }
	}

	@Test
	fun `the safety level - another teacher 404, a student 403, no session 401, and nothing changes`() {
		val body = """{"level": "STRICTER"}"""
		safetyLevel(mockMvc.loginAs(SeedIds.TEACHER_OKAFOR), SeedIds.CLASS_7B, body).andExpect { status { isNotFound() } }
		safetyLevel(mockMvc.loginAs(SeedIds.STUDENT_7F3A), SeedIds.CLASS_7B, body).andExpect { status { isForbidden() } }
		safetyLevel(null, SeedIds.CLASS_7B, body).andExpect { status { isUnauthorized() } }
		assertEquals("STANDARD", levelOf(SeedIds.CLASS_7B))
		assertEquals(0, jdbc.queryForObject("select count(*) from teacher_action", Int::class.java))
	}

	@Test
	fun `a missing or unknown safety level gives 400 with the field name only, never the value`(output: CapturedOutput) {
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val bodies = listOf(
			"""{"level": "SECRET-LEVEL-42"}""", """{"level": "stricter-SECRET-LEVEL-42"}""", """{"level": ""}""",
			"""{"level": null}""", """{}""", """{"note": "SECRET-LEVEL-42"}""", """{"level": ["SECRET-LEVEL-42"]}""",
		)
		for (body in bodies) {
			safetyLevel(teacher, SeedIds.CLASS_7B, body).andExpect {
				status { isBadRequest() }
				jsonPath("$.fields", containsInAnyOrder("level"))
				content { string(not(containsString("SECRET-LEVEL-42"))) }
			}
		}
		assertFalse(output.all.contains("SECRET-LEVEL-42"))
		assertEquals("STANDARD", levelOf(SeedIds.CLASS_7B))
		assertEquals(0, jdbc.queryForObject("select count(*) from teacher_action", Int::class.java))
	}
}
