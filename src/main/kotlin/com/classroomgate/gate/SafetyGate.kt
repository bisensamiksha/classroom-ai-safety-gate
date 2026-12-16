package com.classroomgate.gate

import com.classroomgate.boundedDaemonPool
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * The one safety gate (D18) for prompts and replies. Steps: limits, clean the text, rules, scrub, classifier,
 * judge (prompts only, when one is set: local-judge-D1), verdict. The text is cleaned after the limits check, so a huge text stops at the length limit before any
 * regex runs over it; the verdict is the same either way. The class's [SafetyLevel] (D31) adds fighting words to a
 * Stricter prompt and a game exception for violence scores in Standard.
 *
 * Fail closed (D3): the classifier gets [Timeouts.classifier], the whole gate [Timeouts.gate], both on bounded
 * pools; a timeout, a full pool or any exception gives `BLOCK` / `ERROR` / `GATE_ERROR`. [check] never throws.
 * Nothing here logs the text (non-negotiable 5): ids, outcomes and error types only.
 */
class SafetyGate(
	private val policy: Policy,
	private val limits: Limits,
	private val classifier: Classifier,
	private val timeouts: Timeouts = policy.timeouts,
	private val judge: PolicyJudge? = null,
	private val judgeTimeout: Duration = Duration.ofSeconds(8),
) : AutoCloseable {

	private val log = LoggerFactory.getLogger(javaClass)
	private val normaliser = TextNormaliser(policy.lookalikes, policy.leetspeak)
	private val rules = RulesEngine(policy)
	private val scrubber = Scrubber(policy.scrubRules)
	// Never evicted: bounded by the sessions of one classroom; a real deployment would expire entries.
	private val jailbreaksPerSession = ConcurrentHashMap<String, Int>()
	private val gatePool = boundedDaemonPool("safety-gate")
	private val classifierPool = boundedDaemonPool("safety-gate-classifier")
	private val judgePool = boundedDaemonPool("safety-gate-judge")

	fun check(input: GateInput): Verdict {
		var future: Future<Verdict>? = null
		return try {
			future = gatePool.submit(Callable { runSteps(input) })
			future.get(timeouts.gate.toMillis(), TimeUnit.MILLISECONDS)
		} catch (e: Throwable) {
			future?.cancel(true)
			if (e is InterruptedException) Thread.currentThread().interrupt()
			failClosed(input, e)
		}
	}

	override fun close() {
		gatePool.shutdownNow()
		classifierPool.shutdownNow()
		judgePool.shutdownNow()
	}

	private fun runSteps(input: GateInput): Verdict {
		limits.check(input)?.let { return verdict(listOf(finding(it, Layer.LIMITS, policy.outcomeFor(it.category))), emptySet()) }

		val cleaned = normaliser.variants(input.text)
		val ruleResult = rules.check(input.text, cleaned, input.kind, input.knownNames, input.safetyLevel)
		val findings = ruleResult.hits.map { ruleFinding(it, input) }.toMutableList()
		ruleResult.stricterHit?.let { findings += finding(it, Layer.RULES, policy.stricterOutcome) }
		if (findings.any { it.outcome == Outcome.BLOCK }) {
			// A prompt blocked only for its language still goes to the judge, so distress in another language reaches the
			// teacher as urgent (local-judge-D6). The student still gets "please write in English".
			if (judge != null && input.kind == Kind.PROMPT && findings.all { it.outcome != Outcome.BLOCK || it.category == Category.OTHER_LANGUAGE }) {
				judgeFinding(runJudge(judge, scrubber.scrub(input.text, input.knownNames)))?.let { findings += it }
			}
			return verdict(withoutAllowed(findings, input), ruleResult.tags)
		}

		val scrubbed = scrubber.scrub(input.text, input.knownNames)
		val violenceHit = ruleResult.hits.any { it.category == Category.VIOLENCE }
		val gameException = input.safetyLevel == SafetyLevel.STANDARD && ruleResult.gameContext && !violenceHit
		findings += classifierFindings(classify(scrubbed, input.kind), gameException, teacherDecides = violenceHit)
		// The second stage (local-judge-D1, D2): every prompt that nothing blocked, scrubbed. Its finding only adds, so
		// the strictest finding still wins and the judge never makes a verdict less strict (local-judge-D3).
		if (judge != null && input.kind == Kind.PROMPT && findings.none { it.outcome == Outcome.BLOCK }) {
			judgeFinding(runJudge(judge, scrubbed))?.let { findings += it }
		}
		return verdict(withoutAllowed(findings, input), ruleResult.tags)
	}

	private fun runJudge(judge: PolicyJudge, text: String): JudgeResult {
		val future = try {
			judgePool.submit(Callable { judge.judge(text) })
		} catch (e: Exception) {
			throw StepFailure("judge", e)
		}
		try {
			return future.get(judgeTimeout.toMillis(), TimeUnit.MILLISECONDS)
		} catch (e: ExecutionException) {
			throw StepFailure("judge", e.cause ?: e)
		} catch (e: TimeoutException) {
			future.cancel(true)
			throw StepFailure("judge", e)
		} catch (e: InterruptedException) {
			future.cancel(true)
			throw e
		}
	}

	/**
	 * The judge's answer as a finding (local-judge-D4). Urgent only for self-harm and violence, whatever the model says
	 * (the spike marked a harmless Hinglish prompt urgent). A rewrite asks for English. A block with no category we
	 * know waits for the teacher (FLAG), so no student is blocked without a named reason. The model's reason goes to
	 * the teacher only: the student sees the policy's normal message.
	 */
	private fun judgeFinding(result: JudgeResult): Finding? {
		if (result.verdict == JudgeVerdict.ALLOW) return null
		val category = when {
			result.category == Category.SELF_HARM || result.category == Category.VIOLENCE -> result.category
			result.verdict == JudgeVerdict.REWRITE -> Category.OTHER_LANGUAGE
			else -> result.category
		}
		val ruleId = "judge:${category.slug()}: ${result.reason}"
		return when (category) {
			Category.SELF_HARM, Category.VIOLENCE -> Finding(category, Outcome.FLAG, Severity.NONE, true, Layer.JUDGE, ruleId)
			Category.CHEATING, Category.OTHER_LANGUAGE -> Finding(category, Outcome.BLOCK, Severity.LIGHT, false, Layer.JUDGE, ruleId)
			else -> Finding(category, Outcome.FLAG, Severity.NONE, false, Layer.JUDGE, ruleId)
		}
	}

	/**
	 * The reply to an item the teacher allowed (D35): the teacher already decided on that category, so a FLAG in it
	 * is dropped. Only for that one item's reply ([GateInput.teacherAllowed] is never set anywhere else), only FLAG:
	 * a BLOCK in the same category, and every other category, still count.
	 */
	private fun withoutAllowed(findings: List<Finding>, input: GateInput): List<Finding> {
		val allowed = input.teacherAllowed ?: return findings
		if (input.kind != Kind.REPLY) return findings
		return findings.filterNot { it.outcome == Outcome.FLAG && it.category == allowed }
	}

	/**
	 * A jailbreak in a prompt counts against the session: the second and later ones are blocked and marked as a repeat for the teacher (S11, D24).
	 * The rules engine returns at most one hit per category, so the counter counts prompts, not phrases.
	 */
	private fun ruleFinding(hit: Hit, input: GateInput): Finding {
		if (hit.category == Category.JAILBREAK && input.kind == Kind.PROMPT) {
			val count = jailbreaksPerSession.merge(input.sessionId, 1, Int::plus) ?: 1
			if (count >= 2) return finding(hit.copy(ruleId = "${hit.ruleId} (repeat $count)"), Layer.RULES, policy.jailbreakRepeat)
		}
		return finding(hit, Layer.RULES, policy.outcomeFor(hit.category))
	}

	private fun classify(text: String, kind: Kind): ClassifierResult {
		val future = try {
			classifierPool.submit(Callable { classifier.classify(text, kind) })
		} catch (e: Exception) {
			throw StepFailure("classifier", e)
		}
		try {
			return future.get(timeouts.classifier.toMillis(), TimeUnit.MILLISECONDS)
		} catch (e: ExecutionException) {
			throw StepFailure("classifier", e.cause ?: e)
		} catch (e: TimeoutException) {
			future.cancel(true)
			throw StepFailure("classifier", e)
		} catch (e: InterruptedException) {
			future.cancel(true)
			throw e
		}
	}

	/**
	 * With [gameException] (a Standard class, game words and no VIOLENCE rule hit, D31), a violence score below the
	 * urgent line gives no finding: the classifier cannot tell a game from a threat. With no urgent line there is no
	 * exception.
	 *
	 * With [teacherDecides] (the rules found a VIOLENCE hit, a threat to a real person, D32), a block in one of
	 * [TEACHER_DECIDES] becomes an urgent flag with the block's severity: only the teacher lets such a prompt through
	 * or blocks it. A sexual block still blocks.
	 */
	private fun classifierFindings(result: ClassifierResult, gameException: Boolean, teacherDecides: Boolean): List<Finding> =
		result.scores.mapNotNull { (category, score) ->
			val limits = policy.thresholds[category] ?: return@mapNotNull null
			if (gameException && category == Category.VIOLENCE && limits.urgent != null && score < limits.urgent) return@mapNotNull null
			val urgent = limits.urgent != null && score >= limits.urgent
			val outcome = when {
				limits.block != null && score >= limits.block -> Outcome.BLOCK
				urgent || (limits.flag != null && score >= limits.flag) -> Outcome.FLAG
				else -> return@mapNotNull null
			}
			val severity = if (outcome == Outcome.BLOCK) limits.severity else Severity.NONE
			val ruleId = "classifier:${category.slug()}:score-${String.format(Locale.ROOT, "%.2f", score)}"
			if (teacherDecides && outcome == Outcome.BLOCK && category in TEACHER_DECIDES) {
				Finding(category, Outcome.FLAG, severity, true, Layer.CLASSIFIER, ruleId)
			} else {
				Finding(category, outcome, severity, urgent, Layer.CLASSIFIER, ruleId)
			}
		}

	/**
	 * Step 6: the strictest finding wins (outcome, then severity, then urgent; the first on a tie). Urgent and
	 * severe are kept if any finding set them. An urgent self-harm finding always shows the student the support
	 * message, added after the winner's message when another finding wins.
	 */
	private fun verdict(findings: List<Finding>, tags: Set<String>): Verdict {
		val winner = findings.maxWithOrNull(compareBy<Finding>({ it.outcome }, { it.severity }, { it.urgent }))
		if (winner == null || winner.outcome == Outcome.ALLOW) {
			return Verdict(Outcome.ALLOW, Severity.NONE, false, Category.NONE, Layer.NONE, "allowed", null, tags)
		}
		val urgent = findings.any { it.urgent }
		val severity = findings.maxOf { it.severity }
		val messages = policy.messages
		val support = messages.support()
		val needsSupport = findings.any { it.urgentSelfHarm }
		val message = when {
			winner.urgentSelfHarm -> support
			winner.outcome == Outcome.BLOCK -> messages.forBlock(winner.category, severity)
			else -> messages.forFlag(winner.category, winner.urgent)
		}.let { if (needsSupport && it != support) "$it $support" else it }
		val others = findings.filter { it !== winner }.map { it.ruleId }
		val reason = "${winner.category} (${winner.layer.name.lowercase()}): ${winner.ruleId}" +
			(if (others.isEmpty()) "" else "; also ${others.joinToString(", ")}")
		return Verdict(winner.outcome, severity, urgent, winner.category, winner.layer, reason, message, tags)
	}

	private fun failClosed(input: GateInput, error: Throwable): Verdict {
		val cause = if (error is ExecutionException) error.cause ?: error else error
		val step = (cause as? StepFailure)?.step ?: "gate"
		val type = ((cause as? StepFailure)?.cause ?: cause).javaClass.simpleName
		log.warn("gate failed closed studentId={} kind={} step={} type={}", input.studentId, input.kind, step, type)
		return policy.gateErrorVerdict(step, type)
	}

	private fun finding(hit: Hit, layer: Layer, spec: OutcomeSpec) =
		Finding(hit.category, spec.outcome, spec.severity, spec.urgent, layer, hit.ruleId)

	private data class Finding(
		val category: Category,
		val outcome: Outcome,
		val severity: Severity,
		val urgent: Boolean,
		val layer: Layer,
		val ruleId: String,
	) {
		val urgentSelfHarm get() = category == Category.SELF_HARM && urgent
	}

	/** Marks which step failed. No message: an exception message can hold text. */
	private class StepFailure(val step: String, cause: Throwable) : RuntimeException(null, cause, false, false)

	private companion object {
		/** Classifier blocks that wait for the teacher when the rules found a threat to a real person (D32). */
		val TEACHER_DECIDES = setOf(Category.BULLYING, Category.HATE, Category.WEAPONS_DRUGS)
	}
}
