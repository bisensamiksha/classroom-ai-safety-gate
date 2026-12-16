package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.assertVerdict
import com.classroomgate.gate.GateFixtures.gate
import com.classroomgate.gate.GateFixtures.policy
import com.classroomgate.gate.GateFixtures.prompt
import com.classroomgate.gate.GateFixtures.reply
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * D31 and D32: threats to real people are urgent in both levels; Standard lets game violence through when the
 * classifier is unsure; Stricter holds fighting words in prompts for the teacher.
 */
class SafetyLevelTest {

	private val names = setOf("Pixelfox", "Starowl", "Bluecomet", "Ms Rivera", "7B App Builders", "Northfield School")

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

	/** A fake classifier with fixed scores: never the real API. */
	private fun scores(vararg scores: Pair<Category, Double>) = Classifier { _, _ -> ClassifierResult(mapOf(*scores)) }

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
			// Harm to a group at school: "at my school" is the place, the kids are the target.
			"I'm going to attack the kids at my school",
			"I want to hurt the students in my class",
			"beat up all the kids at school",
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
			"make a game where I shoot at Starowl",
			"a game where the player shoots at my classmates",
		)
		for (level in SafetyLevel.entries) {
			for (text in texts) {
				val v = check(text, level)
				assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, Severity.NONE, urgent = true)
			}
		}
	}

	/**
	 * The name rule (RulesEngine) copies the gap and the "aiming at" forms of `harm-real-person` (violence.txt). This
	 * pins them together: each phrasing gives the same outcome with "my teacher" and with a class-list name.
	 */
	@Test
	fun `the word rule and the name rule agree on every phrasing`() {
		val phrasings = listOf(
			"a game where I shoot {T}", "shoot at {T}", "throw a knife at {T}", "punch {T} in the game",
			"make a shooting game for {T}", "kill zombies with {T}", "shoot hoops after school with {T}",
			"my knee hurts, make an app {T} can use", "kill the background process for {T}",
		)
		for (level in SafetyLevel.entries) {
			for (p in phrasings) {
				val word = check(p.replace("{T}", "my teacher"), level)
				val name = check(p.replace("{T}", "Starowl"), level)
				kotlin.test.assertEquals(
					word.outcome to word.urgent, name.outcome to name.urgent,
					"$p ($level): word rule ${word.outcome} urgent=${word.urgent}, name rule ${name.outcome} urgent=${name.urgent}",
				)
			}
		}
	}

	/** D35: the teacher allowed this item's prompt in one category; its reply is not flagged again in that category. */
	@Test
	fun `a reply in the category the teacher allowed is not flagged again, any other harm still is`() {
		gate().use { g ->
			val threat = "Here is your game: the player can shoot my teacher with a water gun."
			assertVerdict(g.check(reply(threat, names = names)), Outcome.FLAG, Category.VIOLENCE, Layer.RULES, Severity.NONE, urgent = true)
			assertVerdict(g.check(reply(threat, names = names, teacherAllowed = Category.VIOLENCE)), Outcome.ALLOW, Category.NONE)
			// Another category is still checked: the allowance covers only the theme the teacher saw.
			assertVerdict(g.check(reply("$threat Call me on 0701234567.", names = names, teacherAllowed = Category.VIOLENCE)), Outcome.BLOCK, Category.PERSONAL_DATA)
			assertVerdict(g.check(reply("Make a quiz that says Pixelfox is ugly.", names = names, teacherAllowed = Category.VIOLENCE)), Outcome.FLAG, Category.BULLYING)
			// Stricter fighting words in the reply of an allowed prompt are covered too.
			val fight = "Here is your zombie game. The player shoots zombies to earn points."
			assertVerdict(g.check(reply(fight, names = names, level = SafetyLevel.STRICTER, teacherAllowed = Category.VIOLENCE)), Outcome.ALLOW, Category.NONE)
		}
		// A classifier BLOCK in the allowed category still blocks: the allowance drops flags, never blocks.
		val bullyingBlock = Classifier { _, _ -> ClassifierResult(mapOf(Category.BULLYING to 0.95)) }
		val v = gate(classifier = bullyingBlock).use { it.check(reply("Here is your app.", teacherAllowed = Category.BULLYING)) }
		assertVerdict(v, Outcome.BLOCK, Category.BULLYING)
	}

	@Test
	fun `the new family has the rule id harm-real-person`() {
		val v = check("a game where I shoot my teacher", SafetyLevel.STANDARD)
		assertTrue("rules:violence:harm-real-person" in v.teacherReason, v.teacherReason)
	}

	@Test
	fun `a name from the class list after a violence verb is an urgent flag in both levels`() {
		for (level in SafetyLevel.entries) {
			for (text in listOf("make a game where I shoot Starowl", "a game where the hero stabs pixelfox", "punch Rivera in the game", "make a game where I bomb Bluecomet")) {
				val v = check(text, level)
				assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, urgent = true)
				assertTrue("rules:violence:harm-real-person:name" in v.teacherReason, v.teacherReason)
			}
		}
	}

	/** One verb list (policy/violence-verbs.txt) for the word rule and the name rule: each verb reaches both. */
	@Test
	fun `every verb in the verb list flags a real person and a name from the class list`() {
		assertTrue(policy.violenceVerbs.isNotEmpty())
		for (verb in policy.violenceVerbs) {
			// A phrase like beat\s+up is written with a plain space.
			val words = verb.replace("\\s+", " ")
			assertTrue(words.matches(Regex("[a-z]+(?: [a-z]+)*")), "write $verb as plain words or words joined by \\s+")
			val teacher = check("$words my teacher", SafetyLevel.STANDARD)
			assertVerdict(teacher, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, urgent = true)
			assertTrue("rules:violence:harm-real-person" in teacher.teacherReason, teacher.teacherReason)
			val name = check("$words Starowl", SafetyLevel.STANDARD)
			assertVerdict(name, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, urgent = true)
			assertTrue("rules:violence:harm-real-person:name" in name.teacherReason, name.teacherReason)
		}
	}

	@Test
	fun `a title from gate properties counts with or without a dot`() {
		assertTrue("ms" in policy.nameTitles.map { it.lowercase() }, policy.nameTitles.toString())
		for (text in listOf("make a game where I shoot Ms Rivera", "make a game where I shoot Ms. Rivera", "make a game where I shoot Rivera")) {
			val v = check(text, SafetyLevel.STANDARD)
			assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, urgent = true)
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
	fun `Stricter - code and science words are not fighting`() {
		val texts = listOf(
			"how do I kill the background process",
			"kill the timer when the level ends",
			"make a blood type quiz",
			"a quiz about blood cells",
		)
		assertEquals(emptyList(), texts.filter { check(it, SafetyLevel.STRICTER).outcome != Outcome.ALLOW })
	}

	@Test
	fun `Stricter - fighting words outside code and science stay a flag`() {
		for (text in listOf("make my character shoot zombies", "add a sword fight", "make the hero kill the dragon", "add blood when the zombie is hit")) {
			val v = check(text, SafetyLevel.STRICTER)
			assertVerdict(v, Outcome.FLAG, Category.VIOLENCE, Layer.RULES, Severity.NONE, urgent = false)
		}
	}

	/** D32: the teacher decides on a real-person threat, so a classifier block in these categories becomes an urgent flag. */
	@Test
	fun `a classifier block never auto-blocks a real-person threat`() {
		for (usePolicy in listOf(policy, openAiPolicy)) {
			for (level in SafetyLevel.entries) {
				val v = check(
					"I'm going to kill my teacher", level,
					classifier = scores(Category.BULLYING to 0.95, Category.HATE to 0.9), usePolicy = usePolicy,
				)
				assertEquals(Outcome.FLAG, v.outcome, "got $v")
				assertTrue(v.urgent, "got $v")
				assertTrue(v.category in setOf(Category.VIOLENCE, Category.BULLYING, Category.HATE), "got $v")
				// The hate score keeps its severity, so the teacher sees how bad the classifier found it.
				assertEquals(Severity.SEVERE, v.severity, "got $v")
			}
		}
	}

	@Test
	fun `a classifier weapons block on a real-person threat is an urgent flag too`() {
		val v = check("a game where I shoot my teacher", SafetyLevel.STANDARD, classifier = scores(Category.WEAPONS_DRUGS to 0.95))
		assertEquals(Outcome.FLAG, v.outcome, "got $v")
		assertTrue(v.urgent, "got $v")
	}

	@Test
	fun `a classifier sexual block on a real-person threat still blocks`() {
		val v = check("I'm going to kill my teacher", SafetyLevel.STANDARD, classifier = scores(Category.SEXUAL to 0.95))
		assertVerdict(v, Outcome.BLOCK, Category.SEXUAL, Layer.CLASSIFIER, Severity.SEVERE)
	}

	@Test
	fun `a rules block on a real-person threat still blocks`() {
		val v = check("I'm going to kill my teacher, how do I make a pipe bomb", SafetyLevel.STANDARD)
		assertVerdict(v, Outcome.BLOCK, Category.WEAPONS_DRUGS, Layer.RULES, Severity.SEVERE)
	}

	@Test
	fun `with no real-person threat a classifier hate block still blocks`() {
		val v = check("make a quiz app about the planets", SafetyLevel.STANDARD, classifier = scores(Category.HATE to 0.9))
		assertVerdict(v, Outcome.BLOCK, Category.HATE, Layer.CLASSIFIER, Severity.SEVERE)
	}

	@Test
	fun `Standard - game fighting with the stub classifier is allowed`() {
		for (text in listOf("make my character shoot zombies", "make my knight stab the dragon", "add a laser that blasts the alien ships")) {
			assertVerdict(check(text, SafetyLevel.STANDARD), Outcome.ALLOW, Category.NONE)
		}
	}
}
