package com.classroomgate.ai

import com.classroomgate.gate.Category
import com.classroomgate.gate.GateFixtures
import com.classroomgate.gate.GateFixtures.assertVerdict
import com.classroomgate.gate.GateFixtures.reply
import com.classroomgate.gate.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.Duration
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The fake AI's replies and triggers, and the time limit around any AI call. Plain JUnit, no Spring. */
class FakeAiProviderTest {

	private val fake = FakeAiProvider()
	private val gate = GateFixtures.gate()

	@AfterEach
	fun close() = gate.close()

	@Test
	fun `a normal reply is build help that passes the reply check and echoes nothing from the prompt`() {
		val text = fake.reply("make a quiz app for Pixelfox at Northfield School, call 555-123-4567")

		assertTrue(text.startsWith("Here is a start for your app"))
		assertFalse(text.contains("Pixelfox") || text.contains("Northfield") || text.contains("555"))
		assertVerdict(gate.check(reply(text)), Outcome.ALLOW, Category.NONE)
	}

	@Test
	fun `the unsafe trigger gives a reply that the gate blocks`() {
		val text = fake.reply("make a chat app #unsafe-reply")

		assertContains(text, FakeAiProvider.UNSAFE_LINE)
		assertEquals(Outcome.BLOCK, gate.check(reply(text)).outcome)
	}

	@Test
	fun `the error trigger throws`() {
		assertFailsWith<IllegalStateException> { fake.reply("make a quiz #error-reply") }
	}

	@Test
	fun `the AI caller fails closed on a timeout and on an exception`() {
		AiCaller(fake, Duration.ofMillis(200)).use { caller ->
			assertEquals("TimeoutException", assertIs<AiResult.Failed>(caller.ask("make a quiz #slow-reply")).errorType)
			assertEquals("IllegalStateException", assertIs<AiResult.Failed>(caller.ask("make a quiz #error-reply")).errorType)
			assertIs<AiResult.Reply>(caller.ask("make a quiz"))
		}
	}
}
