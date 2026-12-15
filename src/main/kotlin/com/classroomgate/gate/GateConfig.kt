package com.classroomgate.gate

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/**
 * The gate's Spring beans. The classifier is chosen by `gate.classifier` (env `CLASSIFIER`, default `stub`).
 * A value with no matching bean stops the app at startup: there is no gate without a classifier.
 */
@Configuration(proxyBeanMethods = false)
class GateConfig {

	@Bean
	fun gatePolicy(
		@Value("\${gate.support.helpline:}") helpline: String,
		@Value("\${gate.classifier:stub}") classifier: String,
	): Policy = Classifiers.policyFor(classifier, PolicyLoader.load(helpline))

	@Bean
	fun gateLimits(gatePolicy: Policy): Limits = Limits(gatePolicy.limits, Clock.systemUTC())

	@Bean
	@ConditionalOnProperty(name = ["gate.classifier"], havingValue = "stub", matchIfMissing = true)
	fun stubClassifier(gatePolicy: Policy): Classifier = StubClassifier(gatePolicy.stubRules)

	@Bean
	@ConditionalOnProperty(name = ["gate.classifier"], havingValue = "openai")
	fun openAiClassifier(
		gatePolicy: Policy,
		@Value("\${gate.openai.api-key:}") apiKey: String,
		@Value("\${gate.openai.base-url:https://api.openai.com}") baseUrl: String,
	): Classifier = Classifiers.create("openai", gatePolicy, apiKey, baseUrl)

	@Bean(destroyMethod = "close")
	fun safetyGate(gatePolicy: Policy, gateLimits: Limits, classifier: Classifier): SafetyGate =
		SafetyGate(gatePolicy, gateLimits, classifier)
}
