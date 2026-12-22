package com.classroomgate

import com.classroomgate.gate.Classifier
import com.classroomgate.gate.GateInput
import com.classroomgate.gate.Kind
import com.classroomgate.gate.Outcome
import com.classroomgate.gate.SafetyGate
import com.classroomgate.gate.StubClassifier
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertIs

@Import(TestcontainersConfiguration::class)
@SpringBootTest
class ClassroomGateApplicationTests {

	@Autowired
	lateinit var gate: SafetyGate

	@Autowired
	lateinit var classifier: Classifier

	@Test
	fun contextLoads() {
	}

	@Test
	fun `the safety gate is a bean with the stub classifier by default`() {
		assertIs<StubClassifier>(classifier)
		val verdict = gate.check(GateInput(Kind.PROMPT, "make a game about dragons", UUID.randomUUID(), "wiring", emptySet()))
		assertEquals(Outcome.ALLOW, verdict.outcome)
	}

}
