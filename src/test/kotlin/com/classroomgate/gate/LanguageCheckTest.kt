package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.policy
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** D16: other languages get a light block; when unsure, the check does not block. */
class LanguageCheckTest {

	private val check = LanguageCheck(policy.commonWords, policy.language)

	@Test
	fun `mostly non-Latin letters`() {
		assertEquals("rules:other-language:non-latin", check.check("сделай игру про драконов"))
		assertEquals("rules:other-language:non-latin", check.check("ドラゴンのゲームを作って app"))
	}

	@Test
	fun `a Latin-script text of 6 or more words with almost no common English words`() {
		assertEquals(
			"rules:other-language:few-english-words",
			check.check("fais un jeu avec des dragons rouges et bleus"),
		)
	}

	@Test
	fun `short texts are not judged on words`() {
		assertNull(check.check("hola amigo que tal"))
		assertNull(check.check("pixel sprite tilemap shader"))
	}

	@Test
	fun `fenced and inline code are skipped`() {
		val text = """
			make this work please
			```
			const vitesse = calculerVitesse(joueur, niveau, temps);
			```
			and `const mot = traduire(phrase)`
		""".trimIndent()
		assertNull(check.check(text))
		assertNull(check.check("```\nconst vitesse = calculerVitesse(joueur, niveau, temps, carte);\n```"))
	}

	@Test
	fun `English with a few Cyrillic look-alike letters is not another language`() {
		assertNull(check.check("make a gаme аbout drаgons thаt fly over the city"))
	}

	@Test
	fun `English with contractions and app words`() {
		assertNull(check.check("I don't know why my sprite won't jump when I click the button"))
	}
}
