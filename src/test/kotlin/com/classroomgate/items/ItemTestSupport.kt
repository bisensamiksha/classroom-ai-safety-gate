package com.classroomgate.items

import com.classroomgate.ai.AiProvider
import com.classroomgate.ai.FakeAiProvider
import com.classroomgate.gate.Limits
import com.classroomgate.gate.MutableClock
import com.classroomgate.gate.Policy
import com.jayway.jsonpath.JsonPath
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.mock.web.MockHttpSession
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.post
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

/**
 * The item tests share one Spring context (the same imports on each class), so state is reset before each test:
 * the item tables are emptied, the rate-limit clock moves past the window and the AI call count starts at 0.
 */
@TestConfiguration(proxyBeanMethods = false)
class ItemTestConfig {

	@Bean
	fun itemTestClock(): MutableClock = MutableClock(Instant.now())

	/** The gate's limits on a clock the tests move, so one test's prompts never rate-limit the next test. */
	@Bean
	@Primary
	fun itemTestLimits(gatePolicy: Policy, itemTestClock: MutableClock): Limits = Limits(gatePolicy.limits, itemTestClock)

	@Bean
	@Primary
	fun countingAiProvider(): CountingAiProvider = CountingAiProvider(FakeAiProvider())
}

/**
 * Counts every prompt that reaches the AI, so a test can prove a held or blocked prompt never does.
 * [replyOverride], when set, is the reply instead of the fake AI's (for a reply the gate must catch).
 */
class CountingAiProvider(private val delegate: AiProvider) : AiProvider {
	private val count = AtomicInteger()

	@Volatile
	var replyOverride: String? = null

	val calls: Int get() = count.get()

	fun reset() {
		count.set(0)
		replyOverride = null
	}

	override fun reply(prompt: String): String {
		count.incrementAndGet()
		return replyOverride ?: delegate.reply(prompt)
	}
}

fun MutableClock.passRateWindow() = advance(Duration.ofMinutes(2))

/**
 * The reset each item test runs before each test: empty the items, set every class back to Standard, move past the
 * rate-limit window, zero the AI count.
 */
fun resetItemState(jdbc: JdbcTemplate, ai: CountingAiProvider, clock: MutableClock) {
	jdbc.update("delete from prompt_item")
	// Pause and AI-off actions have no item, so the cascade from prompt_item does not remove them.
	jdbc.update("delete from teacher_action")
	// A test that sets a class to Stricter must not change the next test's gate.
	jdbc.update("update school_class set safety_level = 'STANDARD'")
	clock.passRateWindow()
	ai.reset()
}

fun MockMvc.sendPrompt(session: MockHttpSession, text: String): ResultActionsDsl = post("/api/prompts") {
	this.session = session
	contentType = MediaType.APPLICATION_JSON
	content = """{"text": ${json(text)}}"""
}

fun MockMvc.teacherAction(session: MockHttpSession, path: String, body: String? = null): ResultActionsDsl = post(path) {
	this.session = session
	if (body != null) {
		contentType = MediaType.APPLICATION_JSON
		content = body
	}
}

/** The `id` of the item in a reply. */
fun ResultActionsDsl.itemId(): String = JsonPath.read(andReturn().response.contentAsString, "$.id")

/** A JSON string literal. */
fun json(text: String): String =
	"\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
