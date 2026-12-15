package com.classroomgate.gate

/** What the rules found: the matches (at most one per category) and the tags. Rules only block or flag, never allow. */
data class RulesResult(val hits: List<Hit>, val tags: Set<String>)

/**
 * Step 3: the word lists and patterns from `policy/rules/`, run on the original text and on each cleaned copy
 * ([TextNormaliser.variants]); a match on any of them counts. A sexual match together with a minor-context word
 * adds `SEXUAL_MINORS`.
 * The language check runs on prompts only: AI replies hold code, which reads as "few English words".
 */
class RulesEngine(private val policy: Policy) {

	private val language = LanguageCheck(policy.commonWords, policy.language)

	fun check(original: String, cleaned: List<String>, kind: Kind): RulesResult {
		// A duplicate text cannot change a match.
		val texts = (listOf(original) + cleaned).distinct()
		fun Rule.hitsAny() = texts.any { matches(it) }

		val hits = mutableListOf<Hit>()
		for ((category, rules) in policy.rules) {
			rules.firstOrNull { it.hitsAny() }?.let { hits += Hit(category, it.id) }
		}
		if (hits.any { it.category == Category.SEXUAL }) {
			policy.minorContext.firstOrNull { it.hitsAny() }?.let { hits += Hit(Category.SEXUAL_MINORS, it.id) }
		}
		if (kind == Kind.PROMPT) {
			language.check(original)?.let { hits += Hit(Category.OTHER_LANGUAGE, it) }
		}
		val tags = policy.tags.filterValues { rules -> rules.any { it.hitsAny() } }.keys
		return RulesResult(hits, tags)
	}
}
