package com.classroomgate.web

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.http.HttpStatus
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.server.ResponseStatusException
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@ExtendWith(OutputCaptureExtension::class)
class ApiErrorAdviceTest {

	private val advice = ApiErrorAdvice()

	@Test
	fun `an unexpected exception gives 500 with a generic message and its text is not logged`(output: CapturedOutput) {
		val response = advice.unexpected(IllegalStateException("SECRET-PROMPT-123"))

		assertEquals(500, response.statusCode.value())
		assertFalse(response.body.toString().contains("SECRET-PROMPT-123"), "the reply echoes the exception text")
		assertFalse(output.all.contains("SECRET-PROMPT-123"), "the log holds the exception text")
	}

	@Test
	fun `a ResponseStatusException keeps its status and does not echo its reason`() {
		val response = advice.statusException(ResponseStatusException(HttpStatus.CONFLICT, "SECRET-PROMPT-123"))

		assertEquals(409, response.statusCode.value())
		assertFalse(response.body.toString().contains("SECRET-PROMPT-123"), "the reply echoes the reason")
	}

	@Test
	fun `a Spring MVC error keeps its own status`() {
		val response = advice.unexpected(HttpRequestMethodNotSupportedException("PATCH"))

		assertEquals(405, response.statusCode.value())
	}
}
