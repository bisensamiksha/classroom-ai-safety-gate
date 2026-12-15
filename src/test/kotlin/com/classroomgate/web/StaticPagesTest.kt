package com.classroomgate.web

import com.classroomgate.SeedIds
import com.classroomgate.TestcontainersConfiguration
import com.classroomgate.loginAs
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
}
