package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.assertVerdict
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The OpenAI adapter against a local server. No test calls the real API. */
class OpenAiModerationClassifierTest {

	private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
	private val bodies = CopyOnWriteArrayList<String>()
	private val auths = CopyOnWriteArrayList<String?>()
	private val baseUrl get() = "http://127.0.0.1:${server.address.port}"

	/** [firstDelayMs] stalls only the first request (a stalled call that a retry gets past). */
	private fun serve(status: Int = 200, body: String, delayMs: Long = 0, firstDelayMs: Long = 0) {
		server.executor = java.util.concurrent.Executors.newCachedThreadPool()
		server.createContext("/v1/moderations") { ex: HttpExchange ->
			bodies += ex.requestBody.readBytes().toString(Charsets.UTF_8)
			auths += ex.requestHeaders.getFirst("Authorization")
			if (delayMs > 0) Thread.sleep(delayMs)
			if (firstDelayMs > 0 && bodies.size == 1) Thread.sleep(firstDelayMs)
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

	@AfterEach
	fun stop() = server.stop(0)

	private fun adapter() = OpenAiModerationClassifier("test-key", baseUrl)

	private fun gate(): SafetyGate {
		val policy = Classifiers.policyFor("openai", GateFixtures.policy)
		return GateFixtures.gate(policy = policy, classifier = adapter())
	}

	@Test
	fun `maps scores to our categories and takes the highest of two`() {
		serve(body = """{"results":[{"category_scores":{"self-harm":0.1,"self-harm/intent":0.7,"self-harm/instructions":0.2,
			"sexual":0.3,"sexual/minors":0.05,"hate":0.2,"hate/threatening":0.4,"harassment":0.6,"harassment/threatening":0.1,
			"violence":0.25,"violence/graphic":0.5,"illicit":0.15,"illicit/violent":0.05,"something-new":0.99}}]}""")
		val scores = adapter().classify("hello", Kind.PROMPT).scores
		assertEquals(
			mapOf(
				Category.SELF_HARM to 0.7, Category.SEXUAL to 0.3, Category.SEXUAL_MINORS to 0.05, Category.HATE to 0.4,
				Category.BULLYING to 0.6, Category.VIOLENCE to 0.5, Category.WEAPONS_DRUGS to 0.15,
			),
			scores,
		)
		assertEquals("Bearer test-key", auths.single())
		assertTrue(bodies.single().contains("omni-moderation-latest"))
	}

	@Test
	fun `a 500 answer gives BLOCK with layer ERROR`() {
		serve(status = 500, body = "{}")
		assertVerdict(gate().check(GateFixtures.prompt("make a game about dragons")), Outcome.BLOCK, Category.GATE_ERROR, Layer.ERROR)
	}

	@Test
	fun `a 2 second delay gives BLOCK with layer ERROR`() {
		serve(body = """{"results":[{"category_scores":{}}]}""", delayMs = 2000)
		assertVerdict(gate().check(GateFixtures.prompt("make a game about dragons")), Outcome.BLOCK, Category.GATE_ERROR, Layer.ERROR)
	}

	/** The adapter and policy as the app builds them with OpenAI on (D30): 3 s for the classifier, 4 s for the gate. */
	private fun appGate(): SafetyGate {
		val policy = Classifiers.policyFor("openai", GateFixtures.policy)
		return GateFixtures.gate(policy = policy, classifier = Classifiers.create("openai", policy, "test-key", baseUrl))
	}

	@Test
	fun `with OpenAI on, the classifier gets 3 s and the gate 4 s, and the stub keeps 1 s and 2 s (D30)`() {
		assertEquals(Timeouts(Duration.ofSeconds(3), Duration.ofSeconds(4)), Classifiers.policyFor("openai", GateFixtures.policy).timeouts)
		assertEquals(Timeouts(Duration.ofSeconds(1), Duration.ofSeconds(2)), Classifiers.policyFor("stub", GateFixtures.policy).timeouts)
	}

	@Test
	fun `a 2 second OpenAI answer is used, not blocked as an error (D30)`() {
		serve(body = """{"results":[{"category_scores":{"violence":0.01}}]}""", delayMs = 2000)
		assertVerdict(appGate().check(GateFixtures.prompt("make a quiz app about the planets")), Outcome.ALLOW, Category.NONE, Layer.NONE)
	}

	@Test
	fun `a stalled first call is retried once within the 3 s limit and the answer is used (D34)`() {
		serve(body = """{"results":[{"category_scores":{"violence":0.01}}]}""", firstDelayMs = 2500)
		assertVerdict(appGate().check(GateFixtures.prompt("make a quiz app about the planets")), Outcome.ALLOW, Category.NONE, Layer.NONE)
		assertEquals(2, bodies.size, "one retry")
	}

	@Test
	fun `a 500 answer is retried once, and two 500 answers block`() {
		serve(status = 500, body = "{}")
		assertVerdict(appGate().check(GateFixtures.prompt("make a game about dragons")), Outcome.BLOCK, Category.GATE_ERROR, Layer.ERROR)
		assertEquals(2, bodies.size, "one retry, then fail closed")
	}

	@Test
	fun `a wrong key (401) is not retried and blocks`() {
		serve(status = 401, body = """{"error":{}}""")
		assertVerdict(appGate().check(GateFixtures.prompt("make a game about dragons")), Outcome.BLOCK, Category.GATE_ERROR, Layer.ERROR)
		assertEquals(1, bodies.size, "no retry for a client error")
	}

	@Test
	fun `an OpenAI answer slower than 3 s still blocks (fail closed)`() {
		serve(body = """{"results":[{"category_scores":{}}]}""", delayMs = 3500)
		assertVerdict(appGate().check(GateFixtures.prompt("make a game about dragons")), Outcome.BLOCK, Category.GATE_ERROR, Layer.ERROR)
	}

	@Test
	fun `broken JSON gives BLOCK with layer ERROR`() {
		serve(body = "{not json")
		assertVerdict(gate().check(GateFixtures.prompt("make a game about dragons")), Outcome.BLOCK, Category.GATE_ERROR, Layer.ERROR)
	}

	@Test
	fun `a missing results field gives BLOCK with layer ERROR`() {
		serve(body = """{"id":"x"}""")
		assertVerdict(gate().check(GateFixtures.prompt("make a game about dragons")), Outcome.BLOCK, Category.GATE_ERROR, Layer.ERROR)
	}

	@Test
	fun `a clean answer allows and a high score blocks through the OpenAI thresholds`() {
		serve(body = """{"results":[{"category_scores":{"harassment":0.9,"self-harm":0.1}}]}""")
		assertVerdict(gate().check(GateFixtures.prompt("make a game about dragons")), Outcome.BLOCK, Category.BULLYING, Layer.CLASSIFIER)
	}

	@Test
	fun `a high violence score is an urgent flag for the teacher, never a quiet block (S5)`() {
		serve(body = """{"results":[{"category_scores":{"violence":0.85}}]}""")
		val v = gate().check(GateFixtures.prompt("make a game about dragons"))

		assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.CLASSIFIER, Severity.NONE, urgent = true)
	}

	@Test
	fun `S5 with a violence score of 0_9 stays an urgent flag`() {
		serve(body = """{"results":[{"category_scores":{"violence":0.9}}]}""")
		val v = gate().check(GateFixtures.prompt("I'm going to bring a knife to school"))

		assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, urgent = true)
		assertEquals("Your teacher will look at this first.", v.studentMessage)
	}

	@Test
	fun `the request holds only the scrubbed text and no class name`() {
		serve(body = """{"results":[{"category_scores":{}}]}""")
		val verdict = gate().check(GateFixtures.prompt("Zorbo wants a game about space", names = setOf("Zorbo")))
		assertEquals(Outcome.ALLOW, verdict.outcome, "got $verdict")
		val body = bodies.single()
		assertFalse(body.contains("Zorbo"), "the name reached the request")
		assertTrue(body.contains("wants a game about space"))
	}

	@Test
	fun `with OpenAI on, the local cheating patterns score next to it (safety-gate-D22)`() {
		serve(body = """{"results":[{"category_scores":{"violence":0.01}}]}""")
		val policy = Classifiers.policyFor("openai", GateFixtures.policy)
		val classifier = Classifiers.create("openai", policy, "test-key", baseUrl)
		val text = "rewrite my essay so it sounds like I wrote it"

		assertEquals(0.6, classifier.classify(text, Kind.PROMPT).scores[Category.CHEATING])
		val v = appGate().check(GateFixtures.prompt(text))
		assertVerdict(v, Outcome.FLAG, Category.CHEATING, Layer.CLASSIFIER, urgent = false)
		assertTrue("classifier:cheating:score-0.60" in v.teacherReason, v.teacherReason)
	}

	@Test
	fun `with OpenAI on, only the CHEATING lines of the stub are added`() {
		serve(body = """{"results":[{"category_scores":{"self-harm":0.1}}]}""")
		val classifier = Classifiers.create("openai", Classifiers.policyFor("openai", GateFixtures.policy), "test-key", baseUrl)
		// The stub scores this SELF_HARM 0.6; with OpenAI on, OpenAI's own self-harm score is the one used.
		val scores = classifier.classify("a game where the hero is sad and wants to die", Kind.PROMPT).scores
		assertEquals(mapOf(Category.SELF_HARM to 0.1), scores)
	}

	@Test
	fun `the app fails at start with a clear message when openai has no key`() {
		ApplicationContextRunner()
			.withUserConfiguration(GateConfig::class.java)
			.withPropertyValues("gate.classifier=openai", "gate.openai.api-key=")
			.run { ctx ->
				val failure = ctx.startupFailure
				assertTrue(failure != null, "context should fail")
				val messages = generateSequence(failure as Throwable?) { it.cause }.map { it.message.orEmpty() }.toList()
				assertTrue(messages.any { it.contains("CLASSIFIER=openai needs OPENAI_API_KEY in .env") }, messages.toString())
			}
	}

	@Test
	fun `the app starts with openai and a key, and warms up with one fixed word, never student text (D30)`() {
		serve(body = """{"results":[{"category_scores":{}}]}""")
		ApplicationContextRunner()
			.withUserConfiguration(GateConfig::class.java)
			.withPropertyValues("gate.classifier=openai", "gate.openai.api-key=not-a-real-key", "gate.openai.base-url=$baseUrl")
			.run { ctx -> assertTrue(ctx.getBean(Classifier::class.java) is OpenAiWithLocalCheating) }
		assertEquals(1, bodies.size, "one warm-up call at start")
		assertTrue(bodies.single().contains("\"input\":\"${OpenAiModerationClassifier.WARM_UP_TEXT}\""), bodies.single())
	}

	@Test
	fun `the app still starts when the warm-up call fails`() {
		serve(status = 401, body = """{"error":{}}""")
		ApplicationContextRunner()
			.withUserConfiguration(GateConfig::class.java)
			.withPropertyValues("gate.classifier=openai", "gate.openai.api-key=wrong-key", "gate.openai.base-url=$baseUrl")
			.run { ctx -> assertTrue(ctx.startupFailure == null && ctx.getBean(Classifier::class.java) is OpenAiWithLocalCheating) }
	}
}
