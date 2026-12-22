package com.classroomgate.gate

/**
 * The default classifier: deterministic keyword scores from `policy/stub-classifier.txt` for the gray cases
 * (feelings or fiction about death, insults aimed at a person, indirect cheating). No network, no key.
 * Each category gets the highest score of its matching patterns.
 */
class StubClassifier(private val rules: List<StubRule>) : Classifier {

	override fun classify(text: String, kind: Kind): ClassifierResult {
		val scores = mutableMapOf<Category, Double>()
		for (rule in rules) {
			if (rule.pattern.matcher(text).find()) {
				scores.merge(rule.category, rule.score, ::maxOf)
			}
		}
		return ClassifierResult(scores)
	}
}
