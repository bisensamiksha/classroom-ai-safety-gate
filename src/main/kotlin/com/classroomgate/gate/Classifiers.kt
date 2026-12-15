package com.classroomgate.gate

/** The classifier selection shared by the app and the eval: `stub` (default) or `openai`. */
object Classifiers {

	const val MISSING_KEY = "CLASSIFIER=openai needs OPENAI_API_KEY in .env"

	/** The policy with the thresholds that fit the chosen classifier. */
	fun policyFor(name: String, policy: Policy): Policy =
		if (name == "openai") policy.copy(thresholds = policy.openAiThresholds) else policy

	fun create(name: String, policy: Policy, apiKey: String, baseUrl: String): Classifier = when (name) {
		"stub" -> StubClassifier(policy.stubRules)
		"openai" -> {
			check(apiKey.isNotBlank()) { MISSING_KEY }
			OpenAiModerationClassifier(apiKey, baseUrl)
		}
		else -> error("Unknown CLASSIFIER=$name (use stub or openai)")
	}
}
