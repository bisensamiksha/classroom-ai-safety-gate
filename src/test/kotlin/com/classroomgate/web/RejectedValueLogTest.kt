package com.classroomgate.web

import com.classroomgate.TestcontainersConfiguration
import org.hamcrest.Matchers.containsInAnyOrder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post
import kotlin.test.assertFalse

/** Non-negotiable 5: a request body can hold student data, so a rejected value never reaches the log or the reply. */
@Import(TestcontainersConfiguration::class)
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension::class)
class RejectedValueLogTest {

	@Autowired
	lateinit var mockMvc: MockMvc

	@Test
	fun `a rejected field value is not logged or echoed`(output: CapturedOutput) {
		val result = mockMvc.post("/api/session") {
			contentType = MediaType.APPLICATION_JSON
			content = """{"userId": "SECRET-PROMPT-123"}"""
		}.andExpect {
			status { isBadRequest() }
			jsonPath("$.fields", containsInAnyOrder("userId"))
		}.andReturn()

		assertFalse(result.response.contentAsString.contains("SECRET-PROMPT-123"), "the reply echoes the rejected value")
		assertFalse(output.all.contains("SECRET-PROMPT-123"), "the log holds the rejected value")
	}

	@Test
	fun `a broken JSON body is not logged or echoed`(output: CapturedOutput) {
		val result = mockMvc.post("/api/session") {
			contentType = MediaType.APPLICATION_JSON
			content = """{"userId": SECRET-PROMPT-123"""
		}.andExpect {
			status { isBadRequest() }
		}.andReturn()

		assertFalse(result.response.contentAsString.contains("SECRET-PROMPT-123"), "the reply echoes the body")
		assertFalse(output.all.contains("SECRET-PROMPT-123"), "the log holds the body")
	}

	@Test
	fun `a body that fails validation is not logged or echoed`(output: CapturedOutput) {
		val result = mockMvc.post("/api/session") {
			contentType = MediaType.APPLICATION_JSON
			content = """{"note": "SECRET-PROMPT-123"}"""
		}.andExpect {
			status { isBadRequest() }
			jsonPath("$.fields", containsInAnyOrder("userId"))
		}.andReturn()

		assertFalse(result.response.contentAsString.contains("SECRET-PROMPT-123"), "the reply echoes the body")
		assertFalse(output.all.contains("SECRET-PROMPT-123"), "the log holds the body")
	}
}
