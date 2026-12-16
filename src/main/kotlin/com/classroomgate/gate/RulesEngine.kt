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
	private val verbs = "(?:${policy.violenceVerbs.joinToString("|")})"
	private val titles = policy.nameTitles.joinToString("|") { Regex.escape(it) }
	private val title = titles.takeIf { it.isNotEmpty() }?.let { Regex("^(?:$it)\\.?\\s+", RegexOption.IGNORE_CASE) }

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
	 * `harm-real-person:name` (D32): the same three forms as `harm-real-person` in `policy/rules/violence.txt`, with a
	 * whole name from the class list as the target ("a game where I shoot Starowl", "shoot at Starowl", "throw a knife at
	 * Starowl"). Names are per class, so these patterns are built here, not in a policy file; the verbs come from the same
	 * list ([Policy.violenceVerbs]). A teacher's name with a title ("Ms Rivera") also counts by the surname alone, and
	 * with a dot after the title ("Ms. Rivera"). A name is never split into words: the class name "7B App Builders"
	 * must not make "kill the app" a threat.
	 */
	private fun threatToKnownName(texts: List<String>, knownNames: Set<String>): Boolean {
		val forms = knownNames.flatMap { name ->
			val whole = name.trim()
			listOfNotNull(whole, title?.replace(whole, ""))
		}.filter { it.length >= MIN_NAME_LENGTH }.distinct()
		if (forms.isEmpty()) return false
		val dottedTitle = if (titles.isEmpty()) "" else "(?:(?:$titles)\\.\\s*)?"
		val name = "(?<![\\p{L}\\p{N}])$dottedTitle(?:${forms.joinToString("|") { Pattern.quote(it) }})(?![\\p{L}\\p{N}])"
		val pattern = PolicyLoader.compile("\\b$verbs\\b$SPAN$name|$SHOOT_AT$name|$THROW_AT$name")
		return texts.any { pattern.matcher(it).find() }
	}

	private companion object {
		const val NAME_RULE_ID = "rules:violence:harm-real-person:name"

		/**
		 * The gap between the verb and the name, as in `harm-real-person` in `policy/rules/violence.txt`: change both
		 * together. At most 40 characters in one clause, and no guard word anywhere in it (safety-gate-D23).
		 */
		const val SPAN = "(?:(?!\\b(?:with|for|after|before|at|in|from|during|to|like)\\b)[^,.;:!?\\n]){0,40}?"

		/** Aiming at a person, as in the two "at" lines of `policy/rules/violence.txt`: there "at" names the one attacked. */
		const val SHOOT_AT = "\\b(?:shoot|shoots|shooting|shot)\\b(?:\\s+[\\w-]+){0,2}?\\s+at\\s+"
		const val THROW_AT = "\\b(?:throw|throws|throwing|threw)\\s+(?:a|an|the|some|my)?\\s*" +
			"(?:bombs?|knife|knives|grenades?|rocks?|stones?|bricks?)\\s+at\\s+"

		/** A one-letter name would match almost any text. */
		const val MIN_NAME_LENGTH = 2
	}
}
