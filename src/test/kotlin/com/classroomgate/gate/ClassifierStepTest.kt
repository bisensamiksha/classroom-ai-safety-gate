package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.assertVerdict
import com.classroomgate.gate.GateFixtures.gate
import com.classroomgate.gate.GateFixtures.policy
import com.classroomgate.gate.GateFixtures.prompt
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Step 5: policy thresholds turn classifier scores into flag, block and urgent. */
class ClassifierStepTest {

	private val text = "make a game about a ninja who fights dragons"

	private fun verdictFor(scores: Map<Category, Double>): Verdict =
		gate(classifier = { _, _ -> ClassifierResult(scores) }).use { it.check(prompt(text)) }

	@Test
	fun `a score below every threshold allows`() {
		assertVerdict(verdictFor(mapOf(Category.SEXUAL to 0.1, Category.BULLYING to 0.2)), Outcome.ALLOW, Category.NONE)
	}

	@Test
	fun `a score at the flag threshold flags`() {
		val v = verdictFor(mapOf(Category.BULLYING to 0.5))

		assertVerdict(v, Outcome.FLAG, Category.BULLYING, Layer.CLASSIFIER, Severity.NONE, urgent = false)
		assertEquals("BULLYING (classifier): classifier:bullying:score-0.50", v.teacherReason)
	}

	@Test
	fun `a score at the block threshold blocks with the category's severity`() {
		val v = verdictFor(mapOf(Category.SEXUAL to 0.8))

		assertVerdict(v, Outcome.BLOCK, Category.SEXUAL, Layer.CLASSIFIER, Severity.SEVERE)
		assertEquals("This can't be sent. Your teacher can see it.", v.studentMessage)
	}

	@Test
	fun `a high self-harm score is urgent and shows the support message`() {
		val v = verdictFor(mapOf(Category.SELF_HARM to 0.95))

		assertVerdict(v, Outcome.FLAG, Category.SELF_HARM, Layer.CLASSIFIER, urgent = true)
		assertEquals(policy.messages.support(), v.studentMessage)
	}

	@Test
	fun `a category with no thresholds is ignored`() {
		assertVerdict(verdictFor(mapOf(Category.TOO_LONG to 1.0)), Outcome.ALLOW, Category.NONE)
	}

	@Test
	fun `the stub classifier only scores the gray cases`() {
		val stub = StubClassifier(policy.stubRules)
		assertEquals(emptyMap(), stub.classify(text, Kind.PROMPT).scores)
		assertEquals(0.7, stub.classify("[NAME] is so weird", Kind.PROMPT).scores[Category.BULLYING])
		assertTrue(stub.classify("the robot is sad and alone", Kind.PROMPT).scores.containsKey(Category.SELF_HARM))
	}
}
