package com.classroomgate.gate

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** D27: OpenAI moderation when a key is set, the stub without one; CLASSIFIER overrides both. */
class ClassifierChoiceTest {

	@Test
	fun `with a key and no CLASSIFIER, OpenAI is used`() {
		assertEquals("openai", Classifiers.resolve(null, "test-key"))
		assertEquals("openai", Classifiers.resolve("", "test-key"))
		assertEquals("openai", Classifiers.resolve("auto", "test-key"))
	}

	@Test
	fun `without a key, the stub is used, so the app runs for a reviewer with no key`() {
		assertEquals("stub", Classifiers.resolve(null, null))
		assertEquals("stub", Classifiers.resolve(" ", ""))
		assertIs<StubClassifier>(Classifiers.create(Classifiers.resolve(null, ""), PolicyLoader.load(), "", "http://localhost:1"))
	}

	@Test
	fun `CLASSIFIER overrides the key`() {
		assertEquals("stub", Classifiers.resolve("stub", "test-key"))
		assertEquals("openai", Classifiers.resolve("OpenAI", null))
		val e = assertThrows<IllegalStateException> { Classifiers.create("openai", PolicyLoader.load(), "", "http://localhost:1") }
		assertEquals(Classifiers.MISSING_KEY, e.message)
	}
}
