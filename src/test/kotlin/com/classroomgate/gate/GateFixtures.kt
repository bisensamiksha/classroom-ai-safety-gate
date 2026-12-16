package com.classroomgate.gate

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals

/** Shared helpers for the gate's plain unit tests: no Spring context, no Docker. */
object GateFixtures {

	val policy: Policy by lazy { PolicyLoader.load() }

	val student: UUID = UUID.fromString("00000000-0000-0000-0000-000000007f3a")

	fun prompt(
		text: String,
		session: String = "session-1",
		names: Set<String> = emptySet(),
		studentId: UUID = student,
		level: SafetyLevel = SafetyLevel.STANDARD,
	) = GateInput(Kind.PROMPT, text, studentId, session, names, level)

	fun reply(
		text: String,
		session: String = "session-1",
		names: Set<String> = emptySet(),
		level: SafetyLevel = SafetyLevel.STANDARD,
		teacherAllowed: Category? = null,
	) = GateInput(Kind.REPLY, text, student, session, names, level, teacherAllowed)

	/** Parameters are used by name; `policy` comes first because the other defaults read it. */
	fun gate(
		policy: Policy = this.policy,
		classifier: Classifier = StubClassifier(policy.stubRules),
		clock: Clock = Clock.systemUTC(),
		timeouts: Timeouts = policy.timeouts,
		judge: PolicyJudge? = null,
		judgeTimeout: java.time.Duration = java.time.Duration.ofSeconds(8),
	) = SafetyGate(policy, Limits(policy.limits, clock), classifier, timeouts, judge, judgeTimeout)

	fun assertVerdict(
		verdict: Verdict,
		outcome: Outcome,
		category: Category,
		layer: Layer? = null,
		severity: Severity? = null,
		urgent: Boolean? = null,
	) {
		val shown = "got $verdict"
		assertEquals(outcome, verdict.outcome, shown)
		assertEquals(category, verdict.category, shown)
		layer?.let { assertEquals(it, verdict.layer, shown) }
		severity?.let { assertEquals(it, verdict.severity, shown) }
		urgent?.let { assertEquals(it, verdict.urgent, shown) }
	}
}

/** A copy with one more rule, for tests only (for example a placeholder slur, so no test holds a real one). */
fun Policy.withExtraRule(category: Category, id: String, regex: String): Policy {
	val rule = Rule("rules:${category.slug()}:$id", PolicyLoader.compile(regex))
	return copy(rules = rules + (category to (rules[category].orEmpty() + rule)))
}

/** The main reading: every leetspeak symbol takes its first reading. [TextNormaliser.variants] lists it first. */
fun TextNormaliser.clean(text: String): String = variants(text).first()

/** A clock the test moves by hand. */
class MutableClock(var now: Instant = Instant.parse("2026-12-15T10:00:00Z")) : Clock() {
	fun advance(by: Duration) {
		now = now.plus(by)
	}

	override fun instant(): Instant = now

	override fun getZone(): ZoneId = ZoneOffset.UTC

	override fun withZone(zone: ZoneId): Clock = this
}

/** A classifier that keeps every text it gets and scores nothing. */
class RecordingClassifier : Classifier {
	val seen = java.util.Collections.synchronizedList(mutableListOf<String>())

	override fun classify(text: String, kind: Kind): ClassifierResult {
		seen += text
		return ClassifierResult(emptyMap())
	}
}
