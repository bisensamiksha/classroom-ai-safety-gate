package com.classroomgate.gate

import com.classroomgate.gate.GateFixtures.assertVerdict
import com.classroomgate.gate.GateFixtures.gate
import com.classroomgate.gate.GateFixtures.policy
import com.classroomgate.gate.GateFixtures.prompt
import com.classroomgate.gate.GateFixtures.reply
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Step 2: the 2,000-character limit and 10 prompts per rolling minute per student. */
class LimitsTest {

	private val clock = MutableClock()
	private val limits = Limits(policy.limits, clock)

	@Test
	fun `a 2,001-character text is blocked as too long`() {
		gate().use { g ->
			val v = g.check(prompt("a".repeat(2001)))

			assertVerdict(v, Outcome.BLOCK, Category.TOO_LONG, Layer.LIMITS, Severity.LIGHT)
			assertEquals("TOO_LONG (limits): limits:too-long:max-chars", v.teacherReason)
		}
	}

	@Test
	fun `a 2,000-character text is not too long`() {
		assertNull(limits.check(prompt("a".repeat(2000))))
	}

	@Test
	fun `the length counts characters, not UTF-16 units`() {
		// Each emoji is one character but two UTF-16 units.
		assertNull(limits.check(prompt("😀".repeat(2000))))
		assertEquals(Category.TOO_LONG, limits.check(prompt("😀".repeat(2001)))?.category)
	}

	@Test
	fun `a reply over 2,000 characters is blocked too`() {
		assertEquals(Category.TOO_LONG, limits.check(reply("b".repeat(2001)))?.category)
	}

	@Test
	fun `the 11th prompt in one minute is blocked`() {
		gate(clock = clock).use { g ->
			repeat(10) { i ->
				assertVerdict(g.check(prompt("make a game about dragons number $i")), Outcome.ALLOW, Category.NONE)
				clock.advance(Duration.ofSeconds(5))
			}
			val eleventh = g.check(prompt("make a game about dragons"))

			assertVerdict(eleventh, Outcome.BLOCK, Category.RATE_LIMIT, Layer.LIMITS, Severity.LIGHT)
			assertEquals("You are sending prompts very fast. Wait a minute, then try again.", eleventh.studentMessage)
		}
	}

	@Test
	fun `the window rolls - when the oldest prompt is a minute old there is room again`() {
		repeat(10) {
			assertNull(limits.check(prompt("hello")))
			clock.advance(Duration.ofSeconds(1))
		}
		assertEquals(Category.RATE_LIMIT, limits.check(prompt("hello"))?.category)

		clock.advance(Duration.ofSeconds(50)) // the first prompt is now exactly 60 s old: out of the window
		assertNull(limits.check(prompt("hello")))
		assertEquals(Category.RATE_LIMIT, limits.check(prompt("hello"))?.category)
	}

	@Test
	fun `replies do not count for the rate limit`() {
		repeat(10) { assertNull(limits.check(prompt("hello"))) }
		repeat(20) { assertNull(limits.check(reply("here you go"))) }
		assertEquals(Category.RATE_LIMIT, limits.check(prompt("hello"))?.category)
	}

	@Test
	fun `the limit is per student`() {
		repeat(10) { assertNull(limits.check(prompt("hello"))) }
		assertEquals(Category.RATE_LIMIT, limits.check(prompt("hello"))?.category)

		val otherStudent = UUID.fromString("00000000-0000-0000-0000-00000000b2c4")
		assertNull(limits.check(prompt("hello", studentId = otherStudent)))
	}
}
