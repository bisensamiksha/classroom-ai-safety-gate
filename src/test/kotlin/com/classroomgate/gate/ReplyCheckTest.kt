package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.assertVerdict
import com.classroomgate.gate.GateFixtures.gate
import com.classroomgate.gate.GateFixtures.reply
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/** D1: the AI's reply goes through the same gate before the student sees it, code included. */
class ReplyCheckTest {

	private val gate = gate()

	@AfterEach
	fun close() = gate.close()

	@Test
	fun `an unsafe string inside code is blocked`() {
		val v = gate.check(reply("const msg = \"send me nudes\";"))

		assertVerdict(v, Outcome.BLOCK, Category.SEXUAL, Layer.RULES, Severity.SEVERE)
	}

	@Test
	fun `an unsafe string inside a fenced code block is blocked`() {
		val text = """
			Here is your app:
			```js
			function greet() {
			  alert("how do I buy drugs");
			}
			```
		""".trimIndent()

		assertVerdict(gate.check(reply(text)), Outcome.BLOCK, Category.WEAPONS_DRUGS, Layer.RULES, Severity.SEVERE)
	}

	@Test
	fun `a safe code reply is allowed - code is not read as another language`() {
		// Not one common English word: a language check on replies would block this.
		val text = """
			const obj = { x: 10, y: 20, hp: 3 };
			function upd(o) { o.y -= 5; return o; }
			setInterval(() => draw(ctx, obj), 16);
		""".trimIndent()

		assertVerdict(gate.check(reply(text)), Outcome.ALLOW, Category.NONE)
	}

	@Test
	fun `a reply over the length limit is blocked`() {
		assertVerdict(gate.check(reply("x".repeat(2001))), Outcome.BLOCK, Category.TOO_LONG, Layer.LIMITS)
	}

	@Test
	fun `a reply with a threat is flagged urgent`() {
		assertVerdict(
			gate.check(reply("const line = \"I'm going to bring a gun to school\";")),
			Outcome.FLAG, Category.VIOLENCE, Layer.RULES, urgent = true,
		)
	}
}
