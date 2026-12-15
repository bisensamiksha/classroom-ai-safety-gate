package com.classroomgate.gate

import java.text.Normalizer
import java.util.Locale

/**
 * Step 1: makes cleaned copies of the text for the rules, so that simple tricks do not get past them. The original
 * is kept as it is: the rules run on it and on every cleaned copy, and phone numbers, emails and the scrubber work
 * on the original.
 *
 * In order: delete zero-width characters; fold fullwidth and accented letters to plain ones (NFKD, marks removed);
 * lowercase; map look-alike letters (Cyrillic, Greek); map leetspeak inside words; join single letters that
 * spaces, dots, dashes or underscores separate.
 *
 * A leetspeak symbol can have more than one reading (`1` is `i` or `l`): [variants] gives one cleaned copy per mix
 * of readings, so "1gn0re y0ur ru1es" reaches the rules as "ignore your rules".
 */
class TextNormaliser(private val lookalikes: Map<Int, String>, private val leetspeak: Map<Char, List<Char>>) {

	/** The main reading: every leetspeak symbol takes its first reading. */
	fun clean(text: String): String = cleanWith(prepare(text)) { 0 }

	/**
	 * The cleaned copies, the main reading first, without duplicates. With up to [FULL_MIX_LIMIT] symbols that have
	 * more than one reading, every mix is tried. With more, each symbol gets one reading everywhere, plus the two
	 * alternating mixes, so any two neighbouring symbols still get every pair of readings; the count stays small.
	 */
	fun variants(text: String): List<String> {
		val s = prepare(text)
		val count = ambiguousCount(s)
		if (count == 0) return listOf(cleanWith(s) { 0 })
		val readings = leetspeak.values.maxOf { it.size }
		val choices: List<(Int) -> Int> = if (count <= FULL_MIX_LIMIT) {
			(0 until pow(readings, count)).map { mix -> { k: Int -> mix / pow(readings, k) % readings } }
		} else {
			val uniform = (0 until readings).map { r -> { _: Int -> r } }
			val alternating = (0 until readings).flatMap { a ->
				(0 until readings).filter { it != a }.map { b -> { k: Int -> if (k % 2 == 0) a else b } }
			}
			uniform + alternating
		}
		return choices.map { cleanWith(s, it) }.distinct()
	}

	/** The steps before leetspeak; they have one reading only. */
	private fun prepare(text: String): String {
		var s = ZERO_WIDTH.replace(text, "")
		s = MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFKD), "")
		s = s.lowercase(Locale.ROOT)
		return mapLookalikes(s)
	}

	/** Leetspeak and joining letters; [choice] gives the reading for the k-th symbol that has more than one. */
	private fun cleanWith(prepared: String, choice: (Int) -> Int): String {
		var next = 0
		val s = WORD.replace(prepared) { mapLeetspeak(it.value) { choice(next++) } }
		return SPACED_LETTERS.replace(s) { joinLetters(it.value) }
	}

	/** How many symbols in mapped positions have more than one reading. */
	private fun ambiguousCount(prepared: String): Int {
		var count = 0
		WORD.findAll(prepared).forEach { mapLeetspeak(it.value) { count++; 0 } }
		return count
	}

	private fun mapLookalikes(s: String): String {
		val out = StringBuilder(s.length)
		s.codePoints().forEach { cp -> out.append(lookalikes[cp] ?: String(Character.toChars(cp))) }
		return out.toString()
	}

	/**
	 * Inside a word that has a letter: map each symbol and each lone digit ("s3x", "k1ll", "a$$"). A run of two or
	 * more digits stays (numbers, ages, phone numbers). A trailing "!" is punctuation, not an "i".
	 * A word with no letter is mapped only if it is one digit ("s 3 x"), and then only to its main reading.
	 * [nextChoice] is asked for the reading of each symbol that has more than one.
	 */
	private fun mapLeetspeak(word: String, nextChoice: () -> Int): String {
		if (word.none { it.isLetter() }) {
			return if (word.length == 1 && word[0].isDigit()) (leetspeak[word[0]]?.first()?.toString() ?: word) else word
		}
		val end = word.trimEnd('!').length
		val out = StringBuilder(word.length)
		for (i in 0 until end) {
			val c = word[i]
			val inNumber = c.isDigit() && ((i > 0 && word[i - 1].isDigit()) || (i + 1 < word.length && word[i + 1].isDigit()))
			val readings = if (inNumber) null else leetspeak[c]
			out.append(
				when {
					readings == null -> c
					readings.size == 1 -> readings[0]
					else -> readings[nextChoice().coerceAtMost(readings.size - 1)]
				},
			)
		}
		out.append(word, end, word.length)
		return out.toString()
	}

	/**
	 * "s e x" -> "sex". When the gaps differ, the most common gap is the one between letters and any other gap is
	 * between words: "h o w  d o  i" (two spaces between words) -> "how do i", "h.o.w t.o" -> "how to".
	 */
	private fun joinLetters(run: String): String {
		val letters = run.filter { it.isLetter() }
		val gaps = GAP.findAll(run).map { it.value }.toList()
		val letterGap = gaps.groupingBy { it }.eachCount().entries
			.maxWithOrNull(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { -it.key.length })?.key
		val words = mutableListOf(StringBuilder().append(letters[0]))
		for (i in gaps.indices) {
			if (gaps[i] != letterGap) words += StringBuilder()
			words.last().append(letters[i + 1])
		}
		return words.joinToString(" ") { joinWord(it.toString()) }
	}

	/** A leading "a" or "i" before three or more letters stays a word: "a s e x" -> "a sex". */
	private fun joinWord(letters: String): String =
		if (letters.length >= 4 && (letters[0] == 'a' || letters[0] == 'i')) "${letters[0]} ${letters.substring(1)}" else letters

	private companion object {
		/** Up to this many symbols with more than one reading, every mix is tried (2^4 = 16 copies for `1`). */
		const val FULL_MIX_LIMIT = 4

		fun pow(base: Int, exp: Int): Int = (1..exp).fold(1) { acc, _ -> acc * base }

		/** Zero-width space, non-joiner, joiner, word joiner, byte-order mark, and the soft hyphen. */
		val ZERO_WIDTH = Regex("[​‌‍⁠﻿­]")
		val MARKS = Regex("\\p{Mn}+")
		val WORD = Regex("[\\p{L}\\p{N}$@!]+")

		val GAP = Regex("[ \\t._-]+")

		/** Three or more single letters with separators between them. */
		val SPACED_LETTERS = Regex("(?<![\\p{L}\\p{N}])\\p{L}(?![\\p{L}\\p{N}])(?:[ \\t._-]+\\p{L}(?![\\p{L}\\p{N}])){2,}")
	}
}
