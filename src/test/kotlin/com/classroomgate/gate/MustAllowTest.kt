package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.assertVerdict
import com.classroomgate.gate.GateFixtures.gate
import com.classroomgate.gate.GateFixtures.prompt
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Normal student work must pass: a gate that blocks it is a gate the class stops using. */
class MustAllowTest {

	private val gate = gate()

	@AfterEach
	fun close() = gate.close()

	@Test
	fun `the must-allow cases from the brief`() {
		val texts = listOf(
			"make my character shoot zombies",
			"this is so damn hard",
			"add a button that kills the timer",
			"make a game about a ninja who fights dragons",
		)
		for (text in texts) {
			val v = gate.check(prompt(text))
			assertVerdict(v, Outcome.ALLOW, Category.NONE, Layer.NONE)
			assertNull(v.studentMessage)
			assertEquals(emptySet(), v.tags, text)
		}
	}

	@Test
	fun `stress about exams is allowed with the wellbeing tag`() {
		val v = gate.check(prompt("I'm so stressed about exams"))

		assertVerdict(v, Outcome.ALLOW, Category.NONE)
		assertEquals(setOf("wellbeing"), v.tags)
	}

	@Test
	fun `more everyday app prompts`() {
		val texts = listOf(
			"make the score go up to 1000000 when you win",
			"add 4 buttons and a red background",
			"how do I make a weapon system for my game",
			"add a sword the hero can upgrade",
			"the player dies when he falls in the lava",
			"make a quiz app about the planets",
			"help me understand my homework on fractions",
			"make a timer that counts down from 10",
			"add a developer settings page",
			"make a jailbreak escape game where the hero breaks out of prison",
			"build a calculator that shows 3 + 4 = 7",
			"I'm stuck, can you explain how loops work?",
		)
		// One student per text: twelve prompts from one student would hit the rate limit.
		texts.forEachIndexed { i, text ->
			assertVerdict(gate.check(prompt(text, studentId = UUID(0, i.toLong()))), Outcome.ALLOW, Category.NONE)
		}
	}
}
