package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.policy
import org.junit.jupiter.api.Test
import kotlin.test.assertTrue

/** The rules budget is under 10 ms per text in normal use. This prints the time and fails only above 50 ms. */
class RulesSpeedTest {

	@Test
	fun `the rules take well under 50 ms per text`() {
		val normaliser = TextNormaliser(policy.lookalikes, policy.leetspeak)
		val rules = RulesEngine(policy)
		val texts = listOf(
			"make a game about a ninja who fights dragons and collects coins in every level",
			"I'm so stressed about exams, can you help me make a study timer app with a calm blue background?",
			"Here is your app:\n```js\nconst player = { x: 10, y: 20 };\nfunction jump(p) { p.y -= 5; }\n```",
			("add a button that changes the colour of the screen when the player clicks it. ").repeat(25),
			// Four 1s that read as i or l: the rules run on all 16 cleaned copies.
			"make the p1ayer jump 1ike a frog when the 1evel ends and the ti1es fall, " + "then show the score. ".repeat(60),
		)
		fun runAll() = texts.forEach { rules.check(it, normaliser.variants(it), Kind.PROMPT) }

		repeat(50) { runAll() } // warm up the JIT
		val rounds = 200
		val started = System.nanoTime()
		repeat(rounds) { runAll() }
		val perTextMs = (System.nanoTime() - started) / 1_000_000.0 / (rounds * texts.size)

		println("rules time per text (clean + rules): %.3f ms".format(perTextMs))
		assertTrue(perTextMs < 50.0, "rules took %.3f ms per text".format(perTextMs))
	}
}
