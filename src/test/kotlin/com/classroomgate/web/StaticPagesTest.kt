package com.classroomgate.web

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.loginAs
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

@Import(TestcontainersConfiguration::class)
@SpringBootTest
@AutoConfigureMockMvc
class StaticPagesTest {

	@Autowired
	lateinit var mockMvc: MockMvc

	@Test
	fun `the pages need no session, but the API behind them does`() {
		for (page in listOf("/", "/index.html", "/student.html", "/teacher.html", "/app.css", "/app.js")) {
			mockMvc.get(page).andExpect { status { isOk() } }
		}
		mockMvc.get("/api/my/items").andExpect { status { isUnauthorized() } }
	}

	@Test
	fun `a teacher sees the class name with the class id`() {
		val session = mockMvc.loginAs(SeedIds.TEACHER_RIVERA)
		mockMvc.get("/api/me") { this.session = session }.andExpect {
			status { isOk() }
			jsonPath("$.classes[0].id") { value(SeedIds.CLASS_7B.toString()) }
			jsonPath("$.classes[0].name") { value("7B App Builders") }
		}
	}

	@Test
	fun `the teacher page offers the two safety levels with their descriptions as written (D31)`() {
		mockMvc.get("/teacher.html").andExpect {
			content { string(containsString("Games can have fighting, shooting and monsters. Threats to real people, and weapons at school, always come to you first.")) }
			content { string(containsString("Any fighting, shooting or weapons, in games too, wait for you to allow them. Threats to real people still come to you first, marked urgent.")) }
			content { string(containsString("value=\"STANDARD\"")) }
			content { string(containsString("value=\"STRICTER\"")) }
			content { string(containsString("/safety-level")) }
		}
	}

	@Test
	fun `no page shows the AI reply as code, both show a project card (D41)`() {
		for (page in listOf("/teacher.html", "/student.html")) {
			mockMvc.get(page).andExpect {
				content { string(not(containsString("Show the AI reply"))) }
				content { string(not(containsString("el('pre'"))) }
				content { string(containsString("App prototype")) }
			}
		}
		mockMvc.get("/student.html").andExpect {
			content { string(containsString("Ask to publish")) }
			content { string(containsString("/publish-request")) }
		}
		mockMvc.get("/teacher.html").andExpect {
			content { string(containsString("Wants to publish")) }
			content { string(containsString("'keep-prototype'")) }
		}
	}
}
