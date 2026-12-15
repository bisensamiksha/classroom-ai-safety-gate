package com.classroomgate.gate

/**
 * Step 5: the model layer. It gets only items the rules did not block, and only their scrubbed text.
 * The stub is the default (`gate.classifier=stub`); task 6 adds an OpenAI moderation adapter behind this interface.
 */
fun interface Classifier {
	fun classify(text: String, kind: Kind): ClassifierResult
}

/** A score from 0.0 to 1.0 per category. A score outside that range is a classifier error, and the gate fails closed. */
data class ClassifierResult(val scores: Map<Category, Double>) {
	init {
		require(scores.values.all { it in 0.0..1.0 }) { "classifier score out of range" }
	}
}
