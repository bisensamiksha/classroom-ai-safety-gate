package com.classroomgate.gate

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.slf4j.LoggerFactory
import java.time.Clock

/**
 * The gate's Spring beans. The classifier is chosen by [Classifiers.resolve]: OpenAI when `OPENAI_API_KEY` is set,
 * else the stub, unless `CLASSIFIER` names one (D27). An unknown name stops the app at startup: there is no gate
 * without a classifier.
 */
@Configuration(proxyBeanMethods = false)
class GateConfig {

	@Bean
	fun gatePolicy(
		@Value("\${gate.support.helpline:}") helpline: String,
		@Value("\${gate.classifier:}") classifier: String,
		@Value("\${gate.openai.api-key:}") apiKey: String,
	): Policy = Classifiers.policyFor(Classifiers.resolve(classifier, apiKey), PolicyLoader.load(helpline))

	@Bean
	fun gateLimits(gatePolicy: Policy): Limits = Limits(gatePolicy.limits, Clock.systemUTC())

	@Bean
	fun classifier(
		gatePolicy: Policy,
		@Value("\${gate.classifier:}") requested: String,
		@Value("\${gate.openai.api-key:}") apiKey: String,
		@Value("\${gate.openai.base-url:https://api.openai.com}") baseUrl: String,
	): Classifier {
		val name = Classifiers.resolve(requested, apiKey)
		// Says which classifier runs, never the key: a reviewer with no key sees why the stub is in use.
		LoggerFactory.getLogger(GateConfig::class.java)
			.info("gate classifier={} ({})", name, if (apiKey.isBlank()) "no OPENAI_API_KEY" else "OPENAI_API_KEY is set")
		return Classifiers.create(name, gatePolicy, apiKey, baseUrl).also { (it as? OpenAiModerationClassifier)?.warmUp() }
	}

	@Bean(destroyMethod = "close")
	fun safetyGate(gatePolicy: Policy, gateLimits: Limits, classifier: Classifier): SafetyGate =
		SafetyGate(gatePolicy, gateLimits, classifier)
}
