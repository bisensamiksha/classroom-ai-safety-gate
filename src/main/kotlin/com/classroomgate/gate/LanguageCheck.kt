package com.classroomgate.gate

/**
 * The "please write in English" check (D16), without a library. It fires when most letters are not Latin, or when
 * a Latin-script text of enough words has almost no common English words. Code (fenced or inline) is skipped.
 * Short texts are never judged on words: when unsure, it does not block.
 */
class LanguageCheck(private val commonWords: Set<String>, private val settings: LanguageSettings) {

	/** The rule id when the text is in another language, or null. */
	fun check(text: String): String? {
		val prose = INLINE_CODE.replace(FENCED_CODE.replace(text, " "), " ")

		var letters = 0
		var nonLatin = 0
		prose.codePoints().forEach { cp ->
			if (Character.isLetter(cp)) {
				letters++
				if (Character.UnicodeScript.of(cp) != Character.UnicodeScript.LATIN) nonLatin++
			}
		}
		if (letters == 0) return null
		if (nonLatin.toDouble() / letters > settings.maxNonLatinShare) return "rules:other-language:non-latin"

		val words = LATIN_WORD.findAll(prose).map { it.value.lowercase().replace(APOSTROPHE, "") }.toList()
		if (words.size < settings.minWords) return null
		val english = words.count { it in commonWords }
		return if (english.toDouble() / words.size < settings.minEnglishShare) "rules:other-language:few-english-words" else null
	}

	private companion object {
		/** A closed fence, or an open one that runs to the end. */
		val FENCED_CODE = Regex("```[\\s\\S]*?(?:```|$)")
		val INLINE_CODE = Regex("`[^`\\n]*`")
		val LATIN_WORD = Regex("\\p{IsLatin}+(?:['’]\\p{IsLatin}+)*")
		val APOSTROPHE = Regex("['’]")
	}
}
