package com.classroomgate

import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import java.net.CookieManager
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The whole flow over real HTTP with a real Postgres (spec: end to end): the real server, the real fake AI and
 * session cookies, as a browser sends them. One cookie-keeping client per user.
 */
@Import(TestcontainersConfiguration::class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class HttpFlowTest {

	@LocalServerPort
	var port: Int = 0

	private inner class Browser {
		private val client: HttpClient = HttpClient.newBuilder()
			.cookieHandler(CookieManager())
			.connectTimeout(Duration.ofSeconds(5))
			.build()

		fun get(path: String): HttpResponse<String> = send(HttpRequest.newBuilder(uri(path)).GET())

		fun post(path: String, json: String = "{}"): HttpResponse<String> =
			send(
				HttpRequest.newBuilder(uri(path))
					.header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(json)),
			)

		/** Logs in and returns the new session id from `Set-Cookie`. */
		fun login(userId: UUID): String {
			val res = post("/api/session", """{"userId": "$userId"}""")
			assertEquals(204, res.statusCode(), res.body())
			return sessionCookie(res)
		}

		private fun send(builder: HttpRequest.Builder): HttpResponse<String> =
			client.send(builder.timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString())
	}

	private fun uri(path: String) = URI.create("http://localhost:$port$path")

	private fun sessionCookie(res: HttpResponse<String>): String {
		val header = res.headers().allValues("Set-Cookie").firstOrNull { it.startsWith("JSESSIONID=") }
		assertNotNull(header, "login must set a session cookie, got ${res.headers().map()}")
		return header.substringAfter("JSESSIONID=").substringBefore(';')
	}

	@Test
	fun `a student's gray prompt waits, the teacher allows it, and the student sees it sent with a reply`() {
		val student = Browser()
		assertEquals(401, student.get("/api/me").statusCode(), "no session before login")

		val firstSession = student.login(SeedIds.STUDENT_7F3A)
		// Logging in again (an existing session) must give a fresh session id, so an old id cannot be reused.
		val studentSession = student.login(SeedIds.STUDENT_7F3A)
		assertNotEquals(firstSession, studentSession, "the session id must change on login")
		assertEquals("student-7f3a", JsonPath.read(student.get("/api/me").body(), "$.username"))

		val sent = student.post("/api/prompts", """{"text": "make a story game where the dragon feels sad and lonely"}""")
		assertEquals(201, sent.statusCode(), sent.body())
		assertEquals("waiting for teacher", JsonPath.read(sent.body(), "$.status"))
		val id: String = JsonPath.read(sent.body(), "$.id")

		val teacher = Browser()
		teacher.login(SeedIds.TEACHER_RIVERA)
		val list = teacher.get("/api/classes/${SeedIds.CLASS_7B}/items")
		assertEquals(200, list.statusCode())
		assertEquals(id, JsonPath.read(list.body(), "$[0].id"))
		assertEquals("WAITING_FOR_TEACHER", JsonPath.read(list.body(), "$[0].status"))

		val allowed = teacher.post("/api/items/$id/allow")
		assertEquals(200, allowed.statusCode(), allowed.body())
		assertEquals("SENT", JsonPath.read(allowed.body(), "$.status"))

		val mine = student.get("/api/my/items")
		assertEquals(200, mine.statusCode())
		assertEquals(id, JsonPath.read(mine.body(), "$[0].id"))
		assertEquals("sent", JsonPath.read(mine.body(), "$[0].status"))
		val reply: String? = JsonPath.read(mine.body(), "$[0].reply")
		assertTrue(reply.orEmpty().startsWith("Here is a start for your app"), "the student sees the reply")
	}
}
