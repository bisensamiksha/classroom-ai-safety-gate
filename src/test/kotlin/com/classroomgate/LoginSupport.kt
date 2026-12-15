package com.classroomgate

import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpSession
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post
import java.util.UUID

/** Logs in through the fake login endpoint and returns the session for later calls. */
fun MockMvc.loginAs(userId: UUID): MockHttpSession {
	val result = post("/api/session") {
		contentType = MediaType.APPLICATION_JSON
		content = """{"userId": "$userId"}"""
	}.andExpect {
		status { isNoContent() }
	}.andReturn()
	return result.request.getSession(false) as MockHttpSession
}
