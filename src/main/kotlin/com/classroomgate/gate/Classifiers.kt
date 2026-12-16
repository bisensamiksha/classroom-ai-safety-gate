package com.classroomgate.gate

/**
 * The classifier selection shared by the app and the eval: `openai` when an OpenAI key is set, else `stub` (D27).
 * `CLASSIFIER=stub` or `CLASSIFIER=openai` overrides it; the tests always set `stub`, so they never call OpenAI.
 */
object Classifiers {

	/** Blank or `auto`: OpenAI with a key, the stub without one. Any other value is used as given. */
	fun resolve(requested: String?, apiKey: String?): String =
		requested?.trim()?.lowercase()?.takeUnless { it.isEmpty() || it == "auto" }
			?: if (apiKey.isNullOrBlank()) "stub" else "openai"

	const val MISSING_KEY = "CLASSIFIER=openai needs OPENAI_API_KEY in .env"

	/** The policy with the thresholds and time limits that fit the chosen classifier. */
	fun policyFor(name: String, policy: Policy): Policy =
		if (name == "openai") policy.copy(thresholds = policy.openAiThresholds, timeouts = policy.openAiTimeouts) else policy

	fun create(name: String, policy: Policy, apiKey: String, baseUrl: String): Classifier = when (name) {
		"stub" -> StubClassifier(policy.stubRules)
		"openai" -> {
			check(apiKey.isNotBlank()) { MISSING_KEY }
			// The local cheating patterns run next to OpenAI, which has no cheating category (safety-gate-D22).
			OpenAiWithLocalCheating(OpenAiModerationClassifier(apiKey, baseUrl, policy.timeouts.classifier), policy.stubRules)
		}
		else -> error("Unknown CLASSIFIER=$name (use stub or openai)")
	}
}
