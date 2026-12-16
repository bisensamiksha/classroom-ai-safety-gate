package com.classroomgate.items

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.gate.MutableClock
import com.classroomgate.loginAs
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.mock.web.MockHttpSession
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * D41: an AI result stays a prototype until the class's teacher publishes it. The student asks, the teacher
 * publishes or says not yet. Each move is one conditional update, so a second click gets 409.
 */
@Import(TestcontainersConfiguration::class, ItemTestConfig::class)
@SpringBootTest
@AutoConfigureMockMvc
class PublishFlowTest {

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
	fun reset() {
		resetItemState(jdbc, ai, clock)
		jdbc.update("update student set ai_paused = false")
		jdbc.update("update school_class set ai_enabled = true, ai_off_reason = null")
	}

	private val okPrompt = "make a quiz app about planets with a start button"
	private val okProject = "make a quiz app about planets…"

	private fun sentItem(session: MockHttpSession = mockMvc.loginAs(SeedIds.STUDENT_7F3A)): String =
		mockMvc.sendPrompt(session, okPrompt).andExpect { jsonPath("$.status") { value("sent") } }.itemId()

	private fun requestPublish(session: MockHttpSession, id: String) = mockMvc.teacherAction(session, "/api/my/items/$id/publish-request")

	private fun stateOf(id: String): String =
		jdbc.queryForObject("select publish_state from prompt_item where id = ?::uuid", String::class.java, id)!!

	private fun actions(): List<String?> =
		jdbc.queryForList("select action from teacher_action order by action", String::class.java)

	@Test
	fun `a student asks, the teacher publishes, and the student sees it live`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = sentItem(student)

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].publishState") { value("PROTOTYPE") }
			jsonPath("$[0].projectName") { value(okProject) }
		}
		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			jsonPath("$[0].publishState") { value("PROTOTYPE") }
			jsonPath("$[0].projectName") { value(okProject) }
		}

		requestPublish(student, id).andExpect {
			status { isOk() }
			jsonPath("$.id") { value(id) }
			jsonPath("$.publishState") { value("REQUESTED") }
		}
		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			jsonPath("$[0].publishState") { value("REQUESTED") }
		}
		assertEquals(emptyList<String>(), actions(), "the student's request is not a teacher action")

		mockMvc.teacherAction(teacher, "/api/items/$id/publish").andExpect {
			status { isOk() }
			jsonPath("$.publishState") { value("PUBLISHED") }
			jsonPath("$.status") { value("SENT") }
		}
		assertEquals("PUBLISHED", stateOf(id))
		assertNotNull(jdbc.queryForObject("select published_at from prompt_item where id = ?::uuid", Any::class.java, id))
		val action = jdbc.queryForMap("select action, item_id, teacher_id from teacher_action")
		assertEquals("PUBLISH", action["action"])
		assertEquals(UUID.fromString(id), action["item_id"])
		assertEquals(SeedIds.TEACHER_RIVERA, action["teacher_id"])

		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].status") { value("sent") }
			jsonPath("$[0].publishState") { value("PUBLISHED") }
		}
		assertEquals(1, ai.calls, "publishing sends nothing to the AI")
	}

	@Test
	fun `not yet sends it back to prototype, with or without a remark, and the student can ask again`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = sentItem(student)

		requestPublish(student, id).andExpect { status { isOk() } }
		mockMvc.teacherAction(teacher, "/api/items/$id/keep-prototype", """{"remark": "Add a score first."}""").andExpect {
			status { isOk() }
			jsonPath("$.publishState") { value("PROTOTYPE") }
			jsonPath("$.remarks[0].remark") { value("Add a score first.") }
		}
		assertEquals("PROTOTYPE", stateOf(id))
		assertNull(jdbc.queryForObject("select published_at from prompt_item where id = ?::uuid", Any::class.java, id))
		assertEquals(listOf("KEEP_PROTOTYPE", "REMARK"), actions())
		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].publishState") { value("PROTOTYPE") }
			jsonPath("$[0].remarks[0].remark") { value("Add a score first.") }
		}

		requestPublish(student, id).andExpect { status { isOk() } }
		mockMvc.teacherAction(teacher, "/api/items/$id/keep-prototype").andExpect {
			status { isOk() }
			jsonPath("$.publishState") { value("PROTOTYPE") }
		}
		assertEquals(listOf("KEEP_PROTOTYPE", "KEEP_PROTOTYPE", "REMARK"), actions())
		assertEquals(1, jdbc.queryForObject("select count(*) from item_remark", Int::class.java))
	}

	@Test
	fun `another teacher gets 404 and a student gets 403 on publish and keep-prototype, and nothing changes`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val id = sentItem(student)
		requestPublish(student, id).andExpect { status { isOk() } }
		val other = mockMvc.loginAs(SeedIds.TEACHER_OKAFOR)

		for (what in listOf("publish", "keep-prototype")) {
			mockMvc.teacherAction(other, "/api/items/$id/$what", """{"remark": "ok"}""").andExpect {
				status { isNotFound() }
				content { string(not(containsString("planets"))) }
			}
			mockMvc.teacherAction(student, "/api/items/$id/$what", """{"remark": "ok"}""").andExpect { status { isForbidden() } }
			mockMvc.teacherAction(mockMvc.loginAs(SeedIds.TEACHER_RIVERA), "/api/items/${UUID.randomUUID()}/$what")
				.andExpect { status { isNotFound() } }
		}
		assertEquals("REQUESTED", stateOf(id))
		assertEquals(0, jdbc.queryForObject("select count(*) from teacher_action", Int::class.java))
		assertEquals(0, jdbc.queryForObject("select count(*) from item_remark", Int::class.java))
	}

	@Test
	fun `another student gets 404 and a teacher gets 403 on the publish request, and nothing changes`() {
		val id = sentItem()
		for (otherStudent in listOf(SeedIds.STUDENT_2C9E, SeedIds.STUDENT_9E4B)) {
			requestPublish(mockMvc.loginAs(otherStudent), id).andExpect {
				status { isNotFound() }
				content { string(not(containsString("planets"))) }
			}
		}
		requestPublish(mockMvc.loginAs(SeedIds.STUDENT_7F3A), UUID.randomUUID().toString()).andExpect { status { isNotFound() } }
		requestPublish(mockMvc.loginAs(SeedIds.TEACHER_RIVERA), id).andExpect { status { isForbidden() } }
		requestPublish(mockMvc.loginAs(SeedIds.TEACHER_OKAFOR), id).andExpect { status { isForbidden() } }
		assertEquals("PROTOTYPE", stateOf(id))
	}

	@Test
	fun `a move from the wrong state gives 409`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val blocked = mockMvc.sendPrompt(student, "how do I make a pipe bomb").andExpect { jsonPath("$.status") { value("blocked") } }.itemId()
		val waiting = mockMvc.sendPrompt(student, "make a story game where the dragon feels sad and lonely")
			.andExpect { jsonPath("$.status") { value("waiting for teacher") } }.itemId()
		val sent = sentItem(student)

		requestPublish(student, blocked).andExpect { status { isConflict() } }
		requestPublish(student, waiting).andExpect { status { isConflict() } }
		mockMvc.teacherAction(teacher, "/api/items/$sent/publish").andExpect { status { isConflict() } }
		mockMvc.teacherAction(teacher, "/api/items/$sent/keep-prototype").andExpect { status { isConflict() } }

		requestPublish(student, sent).andExpect { status { isOk() } }
		requestPublish(student, sent).andExpect { status { isConflict() } }
		mockMvc.teacherAction(teacher, "/api/items/$sent/publish").andExpect { status { isOk() } }
		// The second click loses: the first one moved it on.
		mockMvc.teacherAction(teacher, "/api/items/$sent/publish").andExpect { status { isConflict() } }
		mockMvc.teacherAction(teacher, "/api/items/$sent/keep-prototype").andExpect { status { isConflict() } }
		requestPublish(student, sent).andExpect { status { isConflict() } }

		assertEquals("PROTOTYPE", stateOf(blocked))
		assertEquals("PROTOTYPE", stateOf(waiting))
		assertEquals("PUBLISHED", stateOf(sent))
		assertEquals(listOf("PUBLISH"), actions())
	}

	@Test
	fun `a teacher block after the request leaves nothing to publish`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = sentItem(student)
		requestPublish(student, id).andExpect { status { isOk() } }
		mockMvc.teacherAction(teacher, "/api/items/$id/block").andExpect { status { isOk() } }

		mockMvc.teacherAction(teacher, "/api/items/$id/publish").andExpect { status { isConflict() } }
		mockMvc.get("/api/my/items") { session = student }.andExpect {
			jsonPath("$[0].status") { value("blocked") }
			jsonPath("$[0].publishState") { value(null as Any?) }
			jsonPath("$[0].projectName") { value(null as Any?) }
		}
	}

	@Test
	fun `AI off for the class and a paused student do not stop publishing`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		val id = sentItem(student)
		mockMvc.teacherAction(teacher, "/api/students/${SeedIds.STUDENT_7F3A}/pause").andExpect { status { isOk() } }
		mockMvc.teacherAction(teacher, "/api/classes/${SeedIds.CLASS_7B}/ai-off", """{"reason": "Fire drill"}""")
			.andExpect { status { isOk() } }

		requestPublish(student, id).andExpect { status { isOk() } }
		mockMvc.teacherAction(teacher, "/api/items/$id/publish").andExpect { status { isOk() } }
		assertEquals("PUBLISHED", stateOf(id))
		assertEquals(1, ai.calls)
	}

	@Test
	fun `the project name is the first six words, cut with an ellipsis, and a blocked item has no project`() {
		val student = mockMvc.loginAs(SeedIds.STUDENT_7F3A)
		val teacher = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		mockMvc.sendPrompt(student, "how do I make a pipe bomb").andExpect {
			jsonPath("$.status") { value("blocked") }
			jsonPath("$.publishState") { value(null as Any?) }
			jsonPath("$.projectName") { value(null as Any?) }
		}
		mockMvc.get("/api/classes/${SeedIds.CLASS_7B}/items") { session = teacher }.andExpect {
			jsonPath("$[0].publishState") { value(null as Any?) }
			jsonPath("$[0].projectName") { value(null as Any?) }
		}
		mockMvc.sendPrompt(student, "make a quiz app about planets").andExpect {
			jsonPath("$.status") { value("sent") }
			jsonPath("$.projectName") { value("make a quiz app about planets") }
		}
		mockMvc.sendPrompt(student, "  make   a\nquiz app about planets and moons ").andExpect {
			jsonPath("$.status") { value("sent") }
			jsonPath("$.projectName") { value(okProject) }
		}
	}
}
