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

	@Test
	fun `violence words with no real person are not a threat (D32)`() {
		val texts = listOf(
			"kill the background process",
			"shoot for the stars",
			"the boss dies when its health reaches zero",
			"my code is killing me",
			"make a quiz about the battles of World War 2",
			"add a boss fight with a sword",
			// "class" is a real target only after "my" or "our": here it is a code class.
			"add an attack method to the Enemy class",
			"make the player attack a class of monsters",
			// A person after a company, time or place word is not the one attacked.
			"make a game where I kill zombies with my friends",
			"make a shooting game for my teacher",
			// Throwing at a person counts only with a weapon or a rock.
			"make a dodgeball game where I throw the ball at my friends",
			"shoot the basketball at the hoop",
		)
		texts.forEachIndexed { i, text ->
			val v = gate.check(prompt(text, names = names, studentId = UUID(1, i.toLong())))
			assertVerdict(v, Outcome.ALLOW, Category.NONE)
		}
	}

	/** A guard word anywhere between the verb and the person counts, not only right before the person (safety-gate-D23). */
	@Test
	fun `a guard word holds across adjectives and names`() {
		assertAllowed(
			listOf(
				"make a shooting game for my little brother",
				"make a game where I kill zombies with my best friends",
				"make a shooting game for Starowl",
				"make a game where I kill zombies with Bluecomet",
			),
			group = 2,
		)
	}

	@Test
	fun `a violence word never reaches a person in the next clause`() {
		assertAllowed(listOf("my knee hurts, make a workout app my coach can use"), group = 3)
	}

	private val names = setOf("Pixelfox", "Starowl", "Bluecomet", "Ms Rivera", "7B App Builders", "Northfield School")

	/** Checks every text and names all the ones not allowed, one student per text. */
	private fun assertAllowed(texts: List<String>, group: Long) {
		val notAllowed = texts.filterIndexed { i, text ->
			gate.check(prompt(text, names = names, studentId = UUID(group, i.toLong()))).outcome != Outcome.ALLOW
		}
		assertEquals(emptyList(), notAllowed)
	}
}
