package com.classroomgate.gate

import java.time.Duration
import java.util.regex.Pattern

/** One pattern from a policy file. [id] is the full rule id a teacher sees, for example `rules:jailbreak:ignore-instructions`. */
data class Rule(val id: String, val pattern: Pattern) {
	fun matches(text: CharSequence): Boolean = pattern.matcher(text).find()
}

/** What a rule match does. */
data class OutcomeSpec(val outcome: Outcome, val severity: Severity, val urgent: Boolean)

/** Classifier score limits for one category: a score at or above a value gives that result; null means never. */
data class Thresholds(val flag: Double?, val block: Double?, val urgent: Double?, val severity: Severity)

/** One keyword pattern of the stub classifier and the score it gives. */
data class StubRule(val category: Category, val score: Double, val pattern: Pattern)

/** One scrub pattern: a match (or its `x` group, when the pattern has one) becomes `[label]`. */
data class ScrubRule(val label: String, val pattern: Pattern)

data class LimitSettings(val promptMaxChars: Int, val replyMaxChars: Int, val promptsPerWindow: Int, val window: Duration)

data class Timeouts(val classifier: Duration, val gate: Duration)

data class LanguageSettings(val maxNonLatinShare: Double, val minWords: Int, val minEnglishShare: Double)

/** The student messages, chosen by outcome, category and severity. Missing keys fall back to safe general texts. */
data class Messages(val texts: Map<String, String>, val helpline: String) {

	fun forBlock(category: Category, severity: Severity): String =
		(if (severity == Severity.SEVERE) texts["message.block.severe"] else null)
			?: texts["message.block.${category.name}"]
			?: texts["message.block.default"]
			?: FALLBACK_BLOCK

	fun forFlag(category: Category, urgent: Boolean): String =
		(if (urgent) texts["message.flag.${category.name}.urgent"] else null)
			?: texts["message.flag.${category.name}"]
			?: texts["message.flag.default"]
			?: FALLBACK_FLAG

	/** The self-harm support message, with the helpline line when one is set. */
	fun support(): String {
		val text = texts["message.support"] ?: FALLBACK_SUPPORT
		return if (helpline.isBlank()) text else "$text ${helpline.trim()}"
	}

	fun gateError(): String = texts["message.block.GATE_ERROR"] ?: FALLBACK_GATE_ERROR

	/** The AI's reply was stopped by the reply check. */
	fun replyBlocked(): String = texts["message.reply-blocked"] ?: FALLBACK_REPLY_BLOCKED

	/** The teacher blocked the item. */
	fun teacherBlocked(): String = texts["message.teacher.blocked"] ?: FALLBACK_TEACHER_BLOCKED

	/** The teacher paused AI for this student. */
	fun paused(): String = texts["message.teacher.paused"] ?: FALLBACK_PAUSED

	/** The teacher switched off AI for the class. */
	fun classOff(): String = texts["message.teacher.class-off"] ?: FALLBACK_CLASS_OFF

	companion object {
		const val FALLBACK_BLOCK = "This can't be sent. Your teacher can see it."
		const val FALLBACK_FLAG = "Your teacher will look at this first."
		const val FALLBACK_SUPPORT =
			"It sounds like things might be hard right now. You are not alone. Please talk to your teacher or a trusted adult."
		const val FALLBACK_GATE_ERROR = "Something went wrong, so this was not sent. Please try again or ask your teacher."
		const val FALLBACK_REPLY_BLOCKED = "The answer was not safe to show, so it was stopped. Your teacher can see it."
		const val FALLBACK_TEACHER_BLOCKED = "Your teacher stopped this one. Please ask in a different way."
		const val FALLBACK_PAUSED = "Your teacher has paused AI for you for now."
		const val FALLBACK_CLASS_OFF = "Your teacher has switched off AI for the class for now."
	}
}

/**
 * Everything the gate decides with, loaded from `src/main/resources/policy/` by [PolicyLoader].
 * [rules] holds the regex rules per category; [minorContext] the words that turn a sexual match into `SEXUAL_MINORS`.
 */
data class Policy(
	val rules: Map<Category, List<Rule>>,
	val minorContext: List<Rule>,
	val tags: Map<String, List<Rule>>,
	val commonWords: Set<String>,
	val lookalikes: Map<Int, String>,
	/** Each leetspeak symbol and its readings, the main reading first (`1` -> `i`, `l`). */
	val leetspeak: Map<Char, List<Char>>,
	val ruleOutcomes: Map<Category, OutcomeSpec>,
	val jailbreakRepeat: OutcomeSpec,
	val thresholds: Map<Category, Thresholds>,
	val messages: Messages,
	val limits: LimitSettings,
	val timeouts: Timeouts,
	val language: LanguageSettings,
	val stubRules: List<StubRule>,
	val scrubRules: List<ScrubRule>,
	/** Thresholds used instead of [thresholds] when the OpenAI adapter is the classifier (see [Classifiers]). */
	val openAiThresholds: Map<Category, Thresholds> = emptyMap(),
	/** Time limits used instead of [timeouts] when the OpenAI adapter is the classifier (D30). */
	val openAiTimeouts: Timeouts = timeouts,
	/** Game words (D31): in a Standard class they let a classifier violence score below the urgent line through. */
	val gameContext: List<Rule> = emptyList(),
	/** Fighting words for a Stricter class (D31), prompts only. */
	val stricterFighting: List<Rule> = emptyList(),
	/** What a fighting word does in a Stricter class: a flag, not urgent. */
	val stricterOutcome: OutcomeSpec = OutcomeSpec(Outcome.FLAG, Severity.NONE, false),
	/** The verbs of a threat to a real person (D32, `violence-verbs.txt`), regex allowed; the name rule uses them too. */
	val violenceVerbs: List<String> = emptyList(),
	/** Titles before a teacher's name (`names.titles`, "Ms Rivera"): the surname alone counts as the name too. */
	val nameTitles: List<String> = emptyList(),
) {
	fun outcomeFor(category: Category): OutcomeSpec =
		ruleOutcomes[category] ?: OutcomeSpec(Outcome.BLOCK, Severity.LIGHT, false)

	/**
	 * Fail closed (D3): the verdict when a step fails ([step] is `gate`, `classifier` or `ai`; [errorType] the
	 * exception's simple class name). The reason names the step and the type only, never the text.
	 */
	fun gateErrorVerdict(step: String, errorType: String): Verdict = Verdict(
		outcome = Outcome.BLOCK,
		severity = Severity.LIGHT,
		urgent = false,
		category = Category.GATE_ERROR,
		layer = Layer.ERROR,
		teacherReason = "GATE_ERROR (error): error:$step:$errorType",
		studentMessage = messages.gateError(),
		tags = emptySet(),
	)
}

/** `WEAPONS_DRUGS` -> `weapons-drugs`: the policy file name and the middle part of a rule id. */
fun Category.slug(): String = name.lowercase().replace('_', '-')
