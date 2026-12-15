package com.classroomgate.gate

import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Step 4 (D22): replaces personal details in the original text with placeholders, for the classifier only.
 * First the patterns from `policy/scrub.txt` in file order (links, emails, handles, dates, phone numbers, long
 * numbers, "my name is ..."), then every name the caller knows (the class list, the teacher, the class, the school).
 */
class Scrubber(rules: List<ScrubRule>) {

	/** Each rule with its placeholder, and whether its pattern has the `x` group, worked out once. */
	private val prepared = rules.map { Prepared(it.pattern, "[${it.label}]", it.pattern.pattern().contains("(?<x>")) }

	fun scrub(text: String, knownNames: Set<String>): String {
		var s = text
		for (rule in prepared) s = replace(s, rule)
		val names = knownNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sortedByDescending { it.length }
		for (name in names) {
			val pattern = PolicyLoader.compile("(?<![\\p{L}\\p{N}])${Pattern.quote(name)}(?![\\p{L}\\p{N}])")
			s = pattern.matcher(s).replaceAll(Matcher.quoteReplacement("[NAME]"))
		}
		return s
	}

	/** Replaces the whole match, or only its `x` group when the pattern has one ("my name is X" keeps "my name is"). */
	private fun replace(text: String, rule: Prepared): String {
		val matcher = rule.pattern.matcher(text)
		val out = StringBuilder()
		var last = 0
		while (matcher.find()) {
			val start = if (rule.hasGroup) matcher.start("x") else matcher.start()
			val end = if (rule.hasGroup) matcher.end("x") else matcher.end()
			if (start < 0) continue
			out.append(text, last, start).append(rule.placeholder)
			last = end
		}
		out.append(text, last, text.length)
		return out.toString()
	}

	private class Prepared(val pattern: Pattern, val placeholder: String, val hasGroup: Boolean)
}
