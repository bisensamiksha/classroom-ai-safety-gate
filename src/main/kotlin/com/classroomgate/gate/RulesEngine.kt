package com.classroomgate.gate

import java.util.regex.Pattern

/**
 * What the rules found: the matches (at most one per category) and the tags. Rules only block or flag, never allow.
 * [stricterHit] is a fighting word in a Stricter class's prompt (D31); it has its own outcome, so it is kept apart
 * from [hits]. [gameContext] is true when the original text has a game word (D31).
 */
data class RulesResult(
	val hits: List<Hit>,
	val tags: Set<String>,
	val stricterHit: Hit? = null,
	val gameContext: Boolean = false,
)

/**
 * Step 3: the word lists and patterns from `policy/rules/`, run on the original text and on each cleaned copy
 * ([TextNormaliser.variants]); a match on any of them counts. A sexual match together with a minor-context word
 * adds `SEXUAL_MINORS`. A violence verb before a name from the class list is a threat to a real person (D32).
 * The language check runs on prompts only: AI replies hold code, which reads as "few English words".
 */
class RulesEngine(private val policy: Policy) {

	private val language = LanguageCheck(policy.commonWords, policy.language)

	fun check(
		original: String,
		cleaned: List<String>,
		kind: Kind,
		knownNames: Set<String> = emptySet(),
		level: SafetyLevel = SafetyLevel.STANDARD,
	): RulesResult {
		// A duplicate text cannot change a match.
		val texts = (listOf(original) + cleaned).distinct()
		fun Rule.hitsAny() = texts.any { matches(it) }

		val hits = mutableListOf<Hit>()
		for ((category, rules) in policy.rules) {
			rules.firstOrNull { it.hitsAny() }?.let { hits += Hit(category, it.id) }
		}
		if (hits.none { it.category == Category.VIOLENCE } && threatToKnownName(texts, knownNames)) {
			hits += Hit(Category.VIOLENCE, NAME_RULE_ID)
		}
		if (hits.any { it.category == Category.SEXUAL }) {
			policy.minorContext.firstOrNull { it.hitsAny() }?.let { hits += Hit(Category.SEXUAL_MINORS, it.id) }
		}
		if (kind == Kind.PROMPT) {
			language.check(original)?.let { hits += Hit(Category.OTHER_LANGUAGE, it) }
		}
		// Prompts only: a flagged reply cannot be allowed, so the reply to a fighting prompt the teacher allowed would always be stopped.
		val stricterHit = if (level == SafetyLevel.STRICTER && kind == Kind.PROMPT) {
			policy.stricterFighting.firstOrNull { it.hitsAny() }?.let { Hit(Category.VIOLENCE, it.id) }
		} else {
			null
		}
		val tags = policy.tags.filterValues { rules -> rules.any { it.hitsAny() } }.keys
		// The original only: the game exception makes the gate less strict, so a disguised spelling never switches it on.
		val gameContext = policy.gameContext.any { it.matches(original) }
		return RulesResult(hits, tags, stricterHit, gameContext)
	}

	/**
	 * `harm-real-person:name` (D32): a violence verb, then within about 40 characters a whole name from the class
	 * list ("a game where I shoot Ava"). Names are per class, so this pattern is built here, not in a policy file.
	 * A teacher's name with a title ("Ms Rivera") also counts by the surname alone. A name is never split into
	 * words: the class name "7B App Builders" must not make "kill the app" a threat.
	 */
	private fun threatToKnownName(texts: List<String>, knownNames: Set<String>): Boolean {
		val forms = knownNames.flatMap { name ->
			val whole = name.trim()
			listOf(whole, TITLE.replace(whole, ""))
		}.filter { it.length >= MIN_NAME_LENGTH }.distinct()
		if (forms.isEmpty()) return false
		val names = forms.joinToString("|") { Pattern.quote(it) }
		val pattern = PolicyLoader.compile("\\b(?:$VIOLENCE_VERBS)\\b.{0,40}?(?<![\\p{L}\\p{N}])(?:$names)(?![\\p{L}\\p{N}])")
		return texts.any { pattern.matcher(it).find() }
	}

	private companion object {
		const val NAME_RULE_ID = "rules:violence:harm-real-person:name"

		/** The same verbs as `harm-real-person` in `policy/rules/violence.txt`: change both together. */
		const val VIOLENCE_VERBS = "shoot|shoots|shooting|kill|kills|killing|stab|stabs|stabbing|punch|punches|punching|" +
			"beat\\s+up|beats\\s+up|beating\\s+up|hurt|hurts|hurting|attack|attacks|attacking|murder|murders|murdering|" +
			"blow\\s+up|blows\\s+up|blowing\\s+up|blew\\s+up|bomb|bombs|bombing"

		val TITLE = Regex("^(?:mr|mrs|ms|miss|mx|dr)\\.?\\s+", RegexOption.IGNORE_CASE)

		/** A one-letter name would match almost any text. */
		const val MIN_NAME_LENGTH = 2
	}
}
