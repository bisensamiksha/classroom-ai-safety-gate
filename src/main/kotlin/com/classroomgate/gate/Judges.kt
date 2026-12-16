package com.classroomgate.gate

import java.time.Duration

/**
 * The judge selection shared by the app and the eval (local-judge-D5): `off` by default, so the Docker run, CI and
 * every test without `JUDGE` work as before. `JUDGE=ollama` turns on the local judge.
 */
object Judges {

	fun create(name: String?, baseUrl: String, model: String, timeout: Duration): OllamaJudge? =
		when (name?.trim()?.lowercase()?.ifEmpty { "off" } ?: "off") {
			"off" -> null
			// A blank line in .env (JUDGE_MODEL=) arrives as "", not as missing: fall back to the defaults.
			"ollama" -> OllamaJudge(baseUrl.ifBlank { OllamaJudge.DEFAULT_BASE_URL }, model.ifBlank { OllamaJudge.DEFAULT_MODEL }, timeout)
			else -> error("Unknown JUDGE=$name (use off or ollama)")
		}

	/** With a judge, the whole gate gets the judge's time on top of its own limit (the judge runs after the classifier). */
	fun timeoutsFor(timeouts: Timeouts, judge: PolicyJudge?, judgeTimeout: Duration): Timeouts =
		if (judge == null) timeouts else timeouts.copy(gate = timeouts.gate.plus(judgeTimeout))
}
