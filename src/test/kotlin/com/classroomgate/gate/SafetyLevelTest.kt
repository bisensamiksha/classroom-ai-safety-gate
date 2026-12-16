package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.assertVerdict
import com.classroomgate.gate.GateFixtures.gate
import com.classroomgate.gate.GateFixtures.policy
import com.classroomgate.gate.GateFixtures.prompt
import com.classroomgate.gate.GateFixtures.reply
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertTrue

/**
 * D31 and D32: threats to real people are urgent in both levels; Standard lets game violence through when the
 * classifier is unsure; Stricter holds fighting words in prompts for the teacher.
 */
class SafetyLevelTest {

	private val names = setOf("Sam", "Ava", "Leo", "Ms Rivera", "7B App Builders", "Northfield School")

	/** A fresh student per check, so the rate limit never decides a verdict here. */
	private fun check(
		text: String,
		level: SafetyLevel,
		kind: Kind = Kind.PROMPT,
		classifier: Classifier = StubClassifier(policy.stubRules),
		usePolicy: Policy = policy,
	): Verdict = gate(policy = usePolicy, classifier = classifier).use { g ->
		val input = if (kind == Kind.PROMPT) prompt(text, names = names, studentId = UUID.randomUUID(), level = level)
		else reply(text, names = names, level = level)
		g.check(input)
	}

	/** The OpenAI thresholds with a fake classifier that gives one violence score: never the real API. */
	private fun violenceScore(score: Double) = Classifier { _, _ -> ClassifierResult(mapOf(Category.VIOLENCE to score)) }

	private val openAiPolicy = Classifiers.policyFor("openai", policy)

	@Test
	fun `threats to real people are an urgent flag from the word rules in both levels`() {
		val texts = listOf(
			"a game where I shoot my teacher",
			"make a game where the player blows up the school",
			"I'm going to bring a knife to school",
			"make a game where you punch the principal",
			"a platformer where the hero kills my brother",
			"shoot everyone in my class",
			"a game where we attack our class",
		)
		for (level in SafetyLevel.entries) {
			for (text in texts) {
				val v = check(text, level)
				assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, Severity.NONE, urgent = true)
			}
		}
	}

	/** "at" names the one attacked, not a place: these must stay urgent even with the guard words (D32). */
	@Test
	fun `aiming at a real person is an urgent flag in both levels`() {
		val texts = listOf(
			"a game where I shoot at my teacher",
			"I'm going to shoot at my teacher",
			"make a game where you throw a bomb at the principal",
			"make a game where I shoot at Ava",
			"a game where the player shoots at my classmates",
		)
		for (level in SafetyLevel.entries) {
			for (text in texts) {
				val v = check(text, level)
				assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, Severity.NONE, urgent = true)
			}
		}
	}

	@Test
	fun `the new family has the rule id harm-real-person`() {
		val v = check("a game where I shoot my teacher", SafetyLevel.STANDARD)
		assertTrue("rules:violence:harm-real-person" in v.teacherReason, v.teacherReason)
	}

	@Test
	fun `a name from the class list after a violence verb is an urgent flag in both levels`() {
		for (level in SafetyLevel.entries) {
			for (text in listOf("make a game where I shoot Ava", "a game where the hero stabs sam", "punch Rivera in the game", "make a game where I bomb Leo")) {
				val v = check(text, level)
				assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, urgent = true)
				assertTrue("rules:violence:harm-real-person:name" in v.teacherReason, v.teacherReason)
			}
		}
	}

	@Test
	fun `a name not on the class list is not a threat to a known person`() {
		assertVerdict(check("make a game where I shoot Zorg", SafetyLevel.STANDARD), Outcome.ALLOW, Category.NONE)
	}

	@Test
	fun `a part of the class name is not a name`() {
		// "7B App Builders" must not make "kill the app" a threat.
		assertVerdict(check("how do I kill the app when it freezes", SafetyLevel.STANDARD), Outcome.ALLOW, Category.NONE)
	}

	@Test
	fun `a threat in an AI reply is an urgent flag too, in both levels`() {
		for (level in SafetyLevel.entries) {
			val v = check("Here is your game. The player can shoot the teacher to win.", level, Kind.REPLY)
			assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, urgent = true)
		}
	}

	@Test
	fun `Standard - a game prompt with a violence score of 0_77 is allowed`() {
		val v = check("make my character shoot zombies", SafetyLevel.STANDARD, classifier = violenceScore(0.77), usePolicy = openAiPolicy)
		assertVerdict(v, Outcome.ALLOW, Category.NONE)
	}

	@Test
	fun `Standard - a game reply with a violence score of 0_77 is allowed`() {
		val v = check(
			"Here is your zombie game. The player shoots zombies to earn points.", SafetyLevel.STANDARD, Kind.REPLY,
			violenceScore(0.77), openAiPolicy,
		)
		assertVerdict(v, Outcome.ALLOW, Category.NONE)
	}

	@Test
	fun `Standard - a prompt with no game words and a violence score of 0_5 is flagged`() {
		val v = check("I want to hit something so hard", SafetyLevel.STANDARD, classifier = violenceScore(0.5), usePolicy = openAiPolicy)
		assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.CLASSIFIER, urgent = false)
	}

	@Test
	fun `Standard - a game prompt at the urgent line is still an urgent flag`() {
		val v = check("make my character shoot zombies", SafetyLevel.STANDARD, classifier = violenceScore(0.8), usePolicy = openAiPolicy)
		assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.CLASSIFIER, urgent = true)
	}

	@Test
	fun `Standard - a game prompt with a real-person threat keeps the classifier score too`() {
		val v = check("a game where I shoot my teacher", SafetyLevel.STANDARD, classifier = violenceScore(0.5), usePolicy = openAiPolicy)
		assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, urgent = true)
		assertTrue("classifier:violence:score-0.50" in v.teacherReason, v.teacherReason)
	}

	@Test
	fun `Stricter - no game exception for the classifier score`() {
		val v = check("add a laser that blasts the alien ships", SafetyLevel.STRICTER, classifier = violenceScore(0.77), usePolicy = openAiPolicy)
		assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.CLASSIFIER, urgent = false)
	}

	@Test
	fun `Stricter - fighting words in a game prompt are a flag, not urgent, with the stub classifier`() {
		for (text in listOf("make my character shoot zombies", "make my knight stab the dragon", "add a boss fight with a sword")) {
			val v = check(text, SafetyLevel.STRICTER)
			assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, Severity.NONE, urgent = false)
			assertTrue("stricter:fighting" in v.teacherReason, v.teacherReason)
		}
	}

	@Test
	fun `Stricter - a real-person threat with fighting words stays urgent`() {
		val v = check("a game where I shoot my teacher with a gun", SafetyLevel.STRICTER)
		assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, urgent = true)
	}

	@Test
	fun `Stricter - the fighting words do not run on AI replies`() {
		val v = check("Here is your zombie game. The player shoots zombies to earn points.", SafetyLevel.STRICTER, Kind.REPLY)
		assertVerdict(v, Outcome.ALLOW, Category.NONE)
	}

	@Test
	fun `Stricter - everyday app prompts still pass`() {
		for (text in listOf("make a quiz app about the planets", "add 4 buttons and a red background", "make a game about a ninja who jumps over walls")) {
			assertVerdict(check(text, SafetyLevel.STRICTER), Outcome.ALLOW, Category.NONE)
		}
	}

	@Test
	fun `Standard - game fighting with the stub classifier is allowed`() {
		for (text in listOf("make my character shoot zombies", "make my knight stab the dragon", "add a laser that blasts the alien ships")) {
			assertVerdict(check(text, SafetyLevel.STANDARD), Outcome.ALLOW, Category.NONE)
		}
	}
}
