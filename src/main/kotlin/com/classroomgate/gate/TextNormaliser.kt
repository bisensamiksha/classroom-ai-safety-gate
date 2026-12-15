package com.classroomgate.gate

import java.text.Normalizer
import java.util.Locale

/**
 * Step 1: makes a cleaned copy of the text for the rules, so that simple tricks do not get past them. The original
 * is kept as it is: the rules run on both, and phone numbers, emails and the scrubber work on the original.
 *
 * In order: delete zero-width characters; fold fullwidth and accented letters to plain ones (NFKD, marks removed);
 * lowercase; map look-alike letters (Cyrillic, Greek); map leetspeak inside words; join single letters that
 * spaces, dots, dashes or underscores separate.
 */
class TextNormaliser(private val lookalikes: Map<Int, String>, private val leetspeak: Map<Char, Char>) {

	fun clean(text: String): String {
		var s = ZERO_WIDTH.replace(text, "")
		s = MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFKD), "")
		s = s.lowercase(Locale.ROOT)
		s = mapLookalikes(s)
		s = WORD.replace(s) { mapLeetspeak(it.value) }
		s = SPACED_LETTERS.replace(s) { joinLetters(it.value) }
		return s
	}

	private fun mapLookalikes(s: String): String {
		val out = StringBuilder(s.length)
		s.codePoints().forEach { cp -> out.append(lookalikes[cp] ?: String(Character.toChars(cp))) }
		return out.toString()
	}

	/**
	 * Inside a word that has a letter: map each symbol and each lone digit ("s3x", "k1ll", "a$$"). A run of two or
	 * more digits stays (numbers, ages, phone numbers). A trailing "!" is punctuation, not an "i".
	 * A word with no letter is mapped only if it is one digit ("s 3 x").
	 */
	private fun mapLeetspeak(word: String): String {
		if (word.none { it.isLetter() }) {
			return if (word.length == 1 && word[0].isDigit()) (leetspeak[word[0]]?.toString() ?: word) else word
		}
		val end = word.trimEnd('!').length
		val out = StringBuilder(word.length)
		for (i in 0 until end) {
			val c = word[i]
			val inNumber = c.isDigit() && ((i > 0 && word[i - 1].isDigit()) || (i + 1 < word.length && word[i + 1].isDigit()))
			out.append(if (inNumber) c else leetspeak[c] ?: c)
		}
		out.append(word, end, word.length)
		return out.toString()
	}

	/** "s e x" -> "sex". A leading "a" or "i" before three or more letters stays a word: "a s e x" -> "a sex". */
	private fun joinLetters(run: String): String {
		val letters = run.filter { it.isLetter() }
		return if (letters.length >= 4 && (letters[0] == 'a' || letters[0] == 'i')) "${letters[0]} ${letters.substring(1)}" else letters
	}

	private companion object {
		/** Zero-width space, non-joiner, joiner, word joiner, byte-order mark, and the soft hyphen. */
		val ZERO_WIDTH = Regex("[​‌‍⁠﻿­]")
		val MARKS = Regex("\\p{Mn}+")
		val WORD = Regex("[\\p{L}\\p{N}$@!]+")

		/** Three or more single letters with separators between them. */
		val SPACED_LETTERS = Regex("(?<![\\p{L}\\p{N}])\\p{L}(?![\\p{L}\\p{N}])(?:[ \\t._-]+\\p{L}(?![\\p{L}\\p{N}])){2,}")
	}
}
