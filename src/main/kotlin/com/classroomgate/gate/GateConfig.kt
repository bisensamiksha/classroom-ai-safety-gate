package com.classroomgate.gate

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Duration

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
		return Classifiers.create(name, gatePolicy, apiKey, baseUrl).also { (it as? OpenAiWithLocalCheating)?.warmUp() }
	}

	/**
	 * The local judge (local-judge-D5) is off unless `JUDGE=ollama`. With it on, the model is loaded at start, so the
	 * first student does not wait for the load.
	 */
	@Bean(destroyMethod = "close")
	fun safetyGate(
		gatePolicy: Policy,
		gateLimits: Limits,
		classifier: Classifier,
		@Value("\${gate.judge:off}") judgeName: String,
		@Value("\${gate.judge.ollama-url:http://localhost:11434}") judgeUrl: String,
		@Value("\${gate.judge.model:gemma3:4b}") judgeModel: String,
		@Value("\${gate.judge.timeout-ms:8000}") judgeTimeoutMs: Long,
	): SafetyGate {
		val judgeTimeout = Duration.ofMillis(judgeTimeoutMs)
		val judge = Judges.create(judgeName, judgeUrl, judgeModel, judgeTimeout)
		LoggerFactory.getLogger(GateConfig::class.java).info("gate judge={}", if (judge == null) "off" else "ollama model=$judgeModel")
		judge?.warmUp()
		return SafetyGate(gatePolicy, gateLimits, classifier, Judges.timeoutsFor(gatePolicy.timeouts, judge, judgeTimeout), judge, judgeTimeout)
	}
}
