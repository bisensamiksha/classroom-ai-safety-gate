package com.classroomgate.gate

import java.time.Clock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** A match from a gate step: the category and the rule id a teacher sees. */
data class Hit(val category: Category, val ruleId: String)

/**
 * Step 2: the length limit and the per-student rate limit (a rolling window). Replies do not count for the rate
 * limit. A prompt that the rate limit stops does not count either, so a student who waits gets back in.
 * The counts live in memory: one server, one classroom (out of scope O7).
 */
class Limits(private val settings: LimitSettings, private val clock: Clock) {

	private val recentPrompts = ConcurrentHashMap<UUID, ArrayDeque<Instant>>()

	fun check(input: GateInput): Hit? {
		if (input.kind == Kind.PROMPT && !takeRateSlot(input.studentId)) {
			return Hit(Category.RATE_LIMIT, "limits:rate-limit:prompts-per-window")
		}
		val max = if (input.kind == Kind.PROMPT) settings.promptMaxChars else settings.replyMaxChars
		if (input.text.codePointCount(0, input.text.length) > max) {
			return Hit(Category.TOO_LONG, "limits:too-long:max-chars")
		}
		return null
	}

	/** True and counted if the student has fewer than the limit in the window that ends now. */
	private fun takeRateSlot(studentId: UUID): Boolean {
		val now = clock.instant()
		val windowStart = now.minus(settings.window)
		var allowed = false
		recentPrompts.compute(studentId) { _, old ->
			val times = old ?: ArrayDeque()
			while (times.isNotEmpty() && !times.first().isAfter(windowStart)) times.removeFirst()
			if (times.size < settings.promptsPerWindow) {
				times.addLast(now)
				allowed = true
			}
			times
		}
		return allowed
	}
}
