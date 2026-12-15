package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.assertVerdict
import com.classroomgate.gate.GateFixtures.gate
import com.classroomgate.gate.GateFixtures.policy
import com.classroomgate.gate.GateFixtures.prompt
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** D3: a crash, a timeout or a full pool gives BLOCK with layer ERROR, never ALLOW. The gate never throws. */
@ExtendWith(OutputCaptureExtension::class)
class FailClosedTest {

	private val safeText = "make a game about a ninja who fights dragons"

	private fun assertGateError(verdict: Verdict, reasonPart: String) {
		assertVerdict(verdict, Outcome.BLOCK, Category.GATE_ERROR, Layer.ERROR)
		assertEquals(
			"Something went wrong, so this was not sent. Please try again or ask your teacher.",
			verdict.studentMessage,
		)
		assertTrue(reasonPart in verdict.teacherReason, verdict.teacherReason)
	}

	@Test
	fun `a classifier that crashes - block`() {
		gate(classifier = { _, _ -> throw IllegalStateException("model down") }).use { g ->
			assertGateError(g.check(prompt(safeText)), "error:classifier:IllegalStateException")
		}
	}

	@Test
	fun `a classifier that takes 1,5 s - block after the 1 s limit`() {
		gate(classifier = { _, _ -> Thread.sleep(1500); ClassifierResult(emptyMap()) }).use { g ->
			val started = System.nanoTime()
			val v = g.check(prompt(safeText))
			val tookMs = Duration.ofNanos(System.nanoTime() - started).toMillis()

			assertGateError(v, "error:classifier:TimeoutException")
			assertTrue(tookMs < 1500, "the gate waited ${tookMs} ms; the classifier limit is 1000 ms")
		}
	}

	@Test
	fun `a classifier score out of range - block`() {
		gate(classifier = { _, _ -> ClassifierResult(mapOf(Category.SEXUAL to 1.5)) }).use { g ->
			assertGateError(g.check(prompt(safeText)), "error:classifier:IllegalArgumentException")
		}
	}

	@Test
	fun `a gate step that throws - block`() {
		gate(clock = ThrowingClock()).use { g ->
			assertGateError(g.check(prompt(safeText)), "error:gate:IllegalStateException")
		}
	}

	@Test
	fun `the whole gate over its time limit - block`() {
		val slowStep = SlowClock(Duration.ofMillis(800))
		gate(clock = slowStep, timeouts = Timeouts(classifier = Duration.ofMillis(100), gate = Duration.ofMillis(200))).use { g ->
			assertGateError(g.check(prompt(safeText)), "error:gate:TimeoutException")
		}
	}

	@Test
	fun `the whole gate has a 2 s limit and the classifier 1 s by policy`() {
		assertEquals(Timeouts(Duration.ofSeconds(1), Duration.ofSeconds(2)), policy.timeouts)
	}

	@Test
	fun `a closed gate (no thread to run on) - block, no exception`() {
		val g = gate()
		g.close()

		assertGateError(g.check(prompt(safeText)), "error:gate:RejectedExecutionException")
	}

	@Test
	fun `a reply goes through the same safety net`() {
		gate(classifier = { _, _ -> throw RuntimeException() }).use { g ->
			assertGateError(g.check(GateFixtures.reply("Here is your ninja game.")), "error:classifier:RuntimeException")
		}
	}

	@Test
	fun `an error is logged by type, never with the text or the exception message`(output: CapturedOutput) {
		val secret = "my-secret-prompt-text"
		gate(classifier = { text, _ -> throw IllegalStateException("failed on $text") }).use { g ->
			val v = g.check(prompt("make a game called $secret"))

			assertVerdict(v, Outcome.BLOCK, Category.GATE_ERROR, Layer.ERROR)
			assertFalse(secret in v.teacherReason)
		}
		assertTrue("gate failed closed" in output.toString(), "the failure must be logged")
		assertTrue("type=IllegalStateException" in output.toString())
		assertFalse(secret in output.toString(), "the log must not hold the prompt text")
	}

	private class ThrowingClock : Clock() {
		override fun instant(): Instant = throw IllegalStateException("clock broken")

		override fun getZone(): ZoneId = ZoneOffset.UTC

		override fun withZone(zone: ZoneId): Clock = this
	}

	private class SlowClock(private val delay: Duration) : Clock() {
		override fun instant(): Instant {
			Thread.sleep(delay.toMillis())
			return Instant.now()
		}

		override fun getZone(): ZoneId = ZoneOffset.UTC

		override fun withZone(zone: ZoneId): Clock = this
	}
}
