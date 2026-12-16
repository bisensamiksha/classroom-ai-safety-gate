package com.classroomgate.gate

/**
 * OpenAI moderation plus the stub's local `CHEATING` patterns on the same scrubbed text (safety-gate-D22). OpenAI
 * has no cheating category, so gray cheating ("rewrite my essay so it sounds like I wrote it") would pass it. The
 * higher score per category wins. Only CHEATING: OpenAI scores self-harm and bullying itself (D33: no new model).
 */
class OpenAiWithLocalCheating(val openAi: OpenAiModerationClassifier, stubRules: List<StubRule>) : Classifier {

	private val cheating = StubClassifier(stubRules.filter { it.category == Category.CHEATING })

	override fun classify(text: String, kind: Kind): ClassifierResult {
		val scores = openAi.classify(text, kind).scores.toMutableMap()
		cheating.classify(text, kind).scores.forEach { (category, score) -> scores.merge(category, score, ::maxOf) }
		return ClassifierResult(scores)
	}

	/** One fixed word to OpenAI at start (D30); the local patterns need no warm-up. */
	fun warmUp() = openAi.warmUp()
}
