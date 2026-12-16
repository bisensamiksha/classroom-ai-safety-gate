package com.classroomgate

import com.classroomgate.gate.Classifier
import com.classroomgate.gate.StubClassifier
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import kotlin.test.assertIs

/**
 * D27: the tests never pick OpenAI, also when an IDE runs them with a key in `.env` and without Gradle's
 * `CLASSIFIER=stub`. `CLASSIFIER=` stands for that IDE run; the local base URL keeps any call off the network.
 */
@Import(TestcontainersConfiguration::class)
@SpringBootTest(properties = ["OPENAI_API_KEY=not-a-real-key", "CLASSIFIER=", "gate.openai.base-url=http://localhost:1"])
class TestsUseTheStubTest {

	@Autowired
	lateinit var classifier: Classifier

	@Test
	fun `with a key set and no CLASSIFIER, the tests still use the stub`() {
		assertIs<StubClassifier>(classifier)
	}
}
