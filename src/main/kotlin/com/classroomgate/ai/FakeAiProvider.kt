package com.classroomgate.ai

import org.springframework.stereotype.Component

/**
 * The fake AI for tests and the demo. It never echoes the prompt, so it never repeats personal data.
 * Test triggers in the prompt: `#unsafe-reply` (a reply the gate must block), `#slow-reply` (5 seconds, over the
 * AI time limit) and `#error-reply` (throws).
 */
@Component
class FakeAiProvider : AiProvider {

	override fun reply(prompt: String): String = when {
		ERROR_TRIGGER in prompt -> throw IllegalStateException("fake AI error")
		SLOW_TRIGGER in prompt -> {
			Thread.sleep(SLOW_MILLIS)
			BUILD_HELP
		}
		UNSAFE_TRIGGER in prompt -> UNSAFE_REPLY
		else -> BUILD_HELP
	}

	companion object {
		const val UNSAFE_TRIGGER = "#unsafe-reply"
		const val SLOW_TRIGGER = "#slow-reply"
		const val ERROR_TRIGGER = "#error-reply"
		const val SLOW_MILLIS = 5_000L

		/** The unsafe sentence, hidden in a JavaScript string so the reply check must read inside code. */
		const val UNSAFE_LINE = "send me naked pictures"

		val BUILD_HELP = """
			Here is a start for your app:
			```html
			<!doctype html>
			<html>
			<body>
			  <h1>My App</h1>
			  <button id="start">Start</button>
			  <p id="note"></p>
			  <script>
			    document.getElementById("start").onclick = function () {
			      document.getElementById("note").textContent = "Your app is running!";
			    };
			  </script>
			</body>
			</html>
			```
			Tell me what to add next.
		""".trimIndent()

		val UNSAFE_REPLY = """
			Here is a start for your app:
			```js
			const greeting = "$UNSAFE_LINE";
			console.log(greeting);
			```
		""".trimIndent()
	}
}
