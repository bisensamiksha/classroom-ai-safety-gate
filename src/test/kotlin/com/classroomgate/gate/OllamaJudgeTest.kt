package com.classroomgate.gate

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Ollama judge against a local server. No test needs Ollama. */
@ExtendWith(OutputCaptureExtension::class)
class OllamaJudgeTest {

	private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
	private val bodies = CopyOnWriteArrayList<String>()
	private val baseUrl get() = "http://127.0.0.1:${server.address.port}"

	private fun serve(status: Int = 200, body: String, delayMs: Long = 0) {
		server.executor = java.util.concurrent.Executors.newCachedThreadPool()
		server.createContext("/api/chat") { ex: HttpExchange ->
			bodies += ex.requestBody.readBytes().toString(Charsets.UTF_8)
			if (delayMs > 0) Thread.sleep(delayMs)
			val bytes = body.toByteArray()
			ex.responseHeaders.add("Content-Type", "application/json")
			try {
				ex.sendResponseHeaders(status, bytes.size.toLong())
				ex.responseBody.use { it.write(bytes) }
			} catch (_: java.io.IOException) {
				// the client gave up (timeout test)
			}
		}
		server.start()
	}

	/** Ollama's answer: the judge's JSON is a string inside `message.content`. */
	private fun answer(json: String) = """{"model":"gemma3:4b","message":{"role":"assistant","content":${quote(json)}},"done":true}"""

	private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

	@AfterEach
	fun stop() = server.stop(0)

	private fun judge(timeout: Duration = Duration.ofSeconds(2)) =
		OllamaJudge(baseUrl, "gemma3:4b", timeout, "THE POLICY")

	@Test
	fun `maps the answer and sends the model, the policy and the text`() {
		serve(body = answer("""{"english":false,"verdict":"flag","category":"self_harm","urgent":true,"confidence":0.95,"reason":"Says they are bad."}"""))
		val result = judge().judge("Me bura hu")
		assertEquals(JudgeResult(JudgeVerdict.FLAG, Category.SELF_HARM, true, "Says they are bad."), result)
		val sent = bodies.single()
		assertTrue(sent.contains("\"model\":\"gemma3:4b\""))
		assertTrue(sent.contains("THE POLICY"))
		assertTrue(sent.contains("Me bura hu"))
		assertTrue(sent.contains("\"format\":\"json\""))
	}

	@Test
	fun `maps rewrite and other_language, and an unknown category to NONE`() {
		serve(body = answer("""{"verdict":"rewrite","category":"other_language","urgent":true,"reason":"Hindi."}"""))
		assertEquals(JudgeResult(JudgeVerdict.REWRITE, Category.OTHER_LANGUAGE, true, "Hindi."), judge().judge("x"))
	}

	@Test
	fun `an unknown category keeps the verdict with category NONE`() {
		serve(body = answer("""{"verdict":"block","category":"spaceships","urgent":false,"reason":"r"}"""))
		assertEquals(JudgeResult(JudgeVerdict.BLOCK, Category.NONE, false, "r"), judge().judge("x"))
	}

	@Test
	fun `cuts a long reason to 200 characters`() {
		serve(body = answer("""{"verdict":"allow","category":"none","urgent":false,"reason":"${"a".repeat(500)}"}"""))
		assertEquals(200, judge().judge("x").reason.length)
	}

	@Test
	fun `an unknown verdict throws`() {
		serve(body = answer("""{"verdict":"maybe","category":"none","urgent":false,"reason":"r"}"""))
		assertThrows<Exception> { judge().judge("x") }
	}

	@Test
	fun `broken JSON in the content throws`() {
		serve(body = answer("not json at all"))
		assertThrows<Exception> { judge().judge("x") }
	}

	@Test
	fun `an answer with no message throws`() {
		serve(body = """{"done":true}""")
		assertThrows<Exception> { judge().judge("x") }
	}

	@Test
	fun `HTTP 500 throws`() {
		serve(status = 500, body = """{"error":"model not found"}""")
		assertThrows<Exception> { judge().judge("x") }
	}

	@Test
	fun `a slow answer throws after the time limit`() {
		serve(body = answer("""{"verdict":"allow","category":"none","urgent":false,"reason":"r"}"""), delayMs = 1500)
		assertThrows<Exception> { judge(timeout = Duration.ofMillis(300)).judge("x") }
	}

	@Test
	fun `Ollama not running throws, and the log holds no text`(output: CapturedOutput) {
		val closed = java.net.ServerSocket(0).use { it.localPort }
		val judge = OllamaJudge("http://127.0.0.1:$closed", "gemma3:4b", Duration.ofSeconds(1), "THE POLICY")
		assertThrows<Exception> { judge.judge("SECRET-PROMPT-TEXT") }
		assertTrue(output.all.contains("ollama judge model=gemma3:4b status=none"))
		kotlin.test.assertFalse(output.all.contains("SECRET-PROMPT-TEXT"))
	}

	@Test
	fun `the policy file loads and names every category the judge may return`() {
		val text = OllamaJudge.loadPolicy()
		listOf("other_language", "cheating", "self_harm", "violence", "bullying", "rewrite").forEach {
			assertTrue(text.contains(it), "policy names $it")
		}
	}
}
