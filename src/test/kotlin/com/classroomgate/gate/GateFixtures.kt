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

	fun prompt(text: String, session: String = "session-1", names: Set<String> = emptySet(), studentId: UUID = student) =
		GateInput(Kind.PROMPT, text, studentId, session, names)

	fun reply(text: String, session: String = "session-1", names: Set<String> = emptySet()) =
		GateInput(Kind.REPLY, text, student, session, names)

	/** Parameters are used by name; `policy` comes first because the other defaults read it. */
	fun gate(
		policy: Policy = this.policy,
		classifier: Classifier = StubClassifier(policy.stubRules),
		clock: Clock = Clock.systemUTC(),
		timeouts: Timeouts = policy.timeouts,
	) = SafetyGate(policy, Limits(policy.limits, clock), classifier, timeouts)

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
