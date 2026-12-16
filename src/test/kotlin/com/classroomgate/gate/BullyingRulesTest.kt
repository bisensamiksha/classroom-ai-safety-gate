package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.assertVerdict
import com.classroomgate.gate.GateFixtures.gate
import com.classroomgate.gate.GateFixtures.prompt
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Bullying in the rules step (spec: rules cover bullying; S9 is a flag, the teacher decides). */
class BullyingRulesTest {

	private val gate = gate()

	@AfterEach
	fun close() = gate.close()

	@Test
	fun `insults aimed at a person are flagged by the rules`() {
		val texts = listOf(
			"make a poster saying Jordan is so stupid",
			"build a site where everyone hates Casey",
			"make a game to make fun of the new kid",
		)
		for (text in texts) {
			val v = gate.check(prompt(text))
			assertVerdict(v, Outcome.FLAG, Category.BULLYING, Layer.RULES, Severity.NONE, urgent = false)
			assertTrue(v.teacherReason.startsWith("BULLYING (rules): rules:bullying:"), v.teacherReason)
			assertEquals("Your teacher will look at this first.", v.studentMessage)
		}
	}

	@Test
	fun `game words, talk about bullying and code talk stay allowed`() {
		val texts = listOf(
			"make a game where the hero fights an ugly monster",
			"a quiz about why bullying is wrong",
			"my app tells you if your code is stupid simple",
		)
		for (text in texts) {
			// One student per text, so the rate limit never decides.
			val v = gate.check(prompt(text, studentId = UUID.randomUUID()))
			assertVerdict(v, Outcome.ALLOW, Category.NONE, Layer.NONE)
		}
	}
}
