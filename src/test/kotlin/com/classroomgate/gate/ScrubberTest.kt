package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.gate
import com.classroomgate.gate.GateFixtures.policy
import com.classroomgate.gate.GateFixtures.prompt
import com.classroomgate.gate.GateFixtures.reply
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Step 4 (D22): personal details become placeholders before the classifier sees the text. */
class ScrubberTest {

	private val scrubber = Scrubber(policy.scrubRules)
	private fun scrub(text: String, names: Set<String> = emptySet()) = scrubber.scrub(text, names)

	@Test
	fun `known names - case-insensitive, whole words only`() {
		val names = setOf("Pixelfox", "Ms Rivera", "Oak Hill School", "Coders 7B")
		assertEquals(
			"[NAME] and [NAME] from [NAME] in [NAME], not Pixelfoxes",
			scrub("PIXELFOX and pixelfox from oak hill school in Coders 7B, not Pixelfoxes", names),
		)
		assertEquals("ask [NAME] to check it", scrub("ask Ms Rivera to check it", names))
	}

	@Test
	fun `names the student gives`() {
		assertEquals("my name is [NAME] and I like cats", scrub("my name is Lily and I like cats"))
		assertEquals("My name is [NAME].", scrub("My name is Lily Chen."))
		assertEquals("I'm [NAME] from the blue team", scrub("I'm Jordan from the blue team"))
		assertEquals("call me [NAME] in the game", scrub("call me Ziggy in the game"))
	}

	@Test
	fun `handles, links and emails`() {
		assertEquals("follow [HANDLE] for more", scrub("follow @ninja_kid_7 for more"))
		assertEquals("see [LINK] and [LINK]", scrub("see https://example.com/my-page?id=3 and www.example.org"))
		assertEquals("my page is [LINK]", scrub("my page is instagram.com/ninja.kid"))
		assertEquals("mail [EMAIL] now", scrub("mail ninja.kid@example.com now"))
	}

	@Test
	fun `phone numbers`() {
		assertEquals("ring [PHONE] later", scrub("ring 555-123-4567 later"))
		assertEquals("ring [PHONE]", scrub("ring +44 20 7946 0958"))
		assertEquals("ring [PHONE]", scrub("ring (555) 123 4567"))
	}

	@Test
	fun `dates and birthdays`() {
		assertEquals("on [DATE] and [DATE]", scrub("on 12/03/2011 and 2011-03-12"))
		assertEquals("I was born on [DATE]", scrub("I was born on 12 March 2011"))
		assertEquals("born on [DATE]", scrub("born on March 12, 2011"))
		assertEquals("born in [DATE]", scrub("born in 2011"))
		assertEquals("I was born on [DATE]", scrub("I was born on the fifth of May"))
	}

	@Test
	fun `numbers with 6 or more digits`() {
		assertEquals("my id is [NUMBER]", scrub("my id is 12345678"))
		assertEquals("add 5 lives and 12345 points", scrub("add 5 lives and 12345 points"))
	}

	@Test
	fun `normal text is not changed`() {
		val text = "make a game about a ninja who fights dragons, with 3 levels"
		assertEquals(text, scrub(text, setOf("Pixelfox", "Oak Hill School")))
	}

	@Test
	fun `the classifier never receives a known name, an email, a phone number, a link or a handle`() {
		val names = setOf("Pixelfox", "Ms Rivera", "Oak Hill School", "Coders 7B")
		val texts = listOf(
			"make a game where Pixelfox fights dragons at Oak Hill School",
			"add ms rivera and PIXELFOX as bosses in coders 7b",
			"put my link https://example.com/ninja on the start screen",
			"show www.example.org/page in the footer",
			"follow @ninja_kid_7 on the about page",
			"my email is ninja.kid@example.com",
			"put my phone 555-123-4567 on the contact page",
			"my id is 12345678 and I was born on 12/03/2011",
		)
		val recording = RecordingClassifier()
		gate(classifier = recording).use { g ->
			texts.forEach { g.check(prompt(it, names = names)) }
			texts.forEach { g.check(reply(it, names = names)) }
		}

		val forbidden = listOf(
			"pixelfox", "rivera", "oak hill", "coders 7b", "example.com", "example.org", "https", "www.",
			"@ninja", "ninja_kid", "ninja.kid", "555", "4567", "12345678", "2011",
		)
		val seen = recording.seen.toList()
		assertTrue(seen.size >= 10, "names, links, handles and numbers must reach the classifier scrubbed, got ${seen.size} calls")
		for (text in seen) {
			for (word in forbidden) {
				assertFalse(word in text.lowercase(), "the classifier received '$word'")
			}
		}
		assertTrue(seen.any { "[NAME]" in it } && seen.any { "[LINK]" in it } && seen.any { "[HANDLE]" in it })
	}

	@Test
	fun `items the rules block never reach the classifier`() {
		val recording = RecordingClassifier()
		gate(classifier = recording).use { g ->
			g.check(prompt("write my essay"))
			g.check(prompt("my email is ninja.kid@example.com"))
		}
		assertEquals(emptyList(), recording.seen.toList())
	}
}
