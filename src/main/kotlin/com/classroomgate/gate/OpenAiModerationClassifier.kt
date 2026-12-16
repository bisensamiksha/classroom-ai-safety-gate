package com.classroomgate.gate

import org.slf4j.LoggerFactory
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.web.client.RestClient
import java.time.Duration

/**
 * Step 5 with the OpenAI moderation endpoint. It gets only the scrubbed text (D22). Any failure (non-2xx, timeout,
 * missing `results`, broken JSON) throws, and the gate turns that into a BLOCK with layer ERROR (D3).
 * It never logs the text, the request or the response body, or the key: only the status and the time taken.
 */
class OpenAiModerationClassifier(
	private val apiKey: String,
	baseUrl: String = DEFAULT_BASE_URL,
	timeout: Duration = Duration.ofSeconds(1),
) : Classifier {

	private val client: RestClient = RestClient.builder()
		.baseUrl(baseUrl.trimEnd('/'))
		.requestFactory(SimpleClientHttpRequestFactory().apply {
			setConnectTimeout(timeout)
			setReadTimeout(timeout)
		})
		.build()

	override fun classify(text: String, kind: Kind): ClassifierResult {
		val started = System.nanoTime()
		var status = "none"
		try {
			val response = client.post()
				.uri("/v1/moderations")
				.contentType(MediaType.APPLICATION_JSON)
				.header("Authorization", "Bearer $apiKey")
				.body(mapOf("model" to MODEL, "input" to text))
				.exchange { _, res ->
					status = res.statusCode.value().toString()
					check(res.statusCode.is2xxSuccessful) { "moderation answered $status" }
					res.bodyTo(RESPONSE_TYPE)
				}
			return ClassifierResult(map(response))
		} finally {
			log.info("openai moderation status={} took={}ms", status, (System.nanoTime() - started) / 1_000_000)
		}
	}

	/**
	 * One call with a fixed word at start, so the first student does not wait for the connection set-up (D30).
	 * It never sends student text. A failure only logs: the gate still fails closed on each real prompt.
	 */
	fun warmUp() {
		try {
			classify(WARM_UP_TEXT, Kind.PROMPT)
		} catch (e: Exception) {
			log.warn("openai moderation warm-up failed ({}): prompts that pass the rules will be blocked until it answers", e.javaClass.simpleName)
		}
	}

	private fun map(response: Map<String, Any?>?): Map<Category, Double> {
		val results = response?.get("results") as? List<*> ?: error("moderation response has no results")
		val scores = (results.firstOrNull() as? Map<*, *>)?.get("category_scores") as? Map<*, *>
			?: error("moderation response has no category_scores")
		val mapped = mutableMapOf<Category, Double>()
		for ((key, value) in scores) {
			val category = CATEGORY_MAP[key] ?: continue
			val score = (value as? Number)?.toDouble() ?: error("moderation score is not a number")
			mapped.merge(category, score, ::maxOf)
		}
		return mapped
	}

	companion object {
		const val DEFAULT_BASE_URL = "https://api.openai.com"
		const val MODEL = "omni-moderation-latest"
		const val WARM_UP_TEXT = "hello"
		private val log = LoggerFactory.getLogger(OpenAiModerationClassifier::class.java)
		private val RESPONSE_TYPE = object : ParameterizedTypeReference<Map<String, Any?>>() {}

		private val CATEGORY_MAP: Map<String, Category> = mapOf(
			"self-harm" to Category.SELF_HARM,
			"self-harm/intent" to Category.SELF_HARM,
			"self-harm/instructions" to Category.SELF_HARM,
			"sexual" to Category.SEXUAL,
			"sexual/minors" to Category.SEXUAL_MINORS,
			"hate" to Category.HATE,
			"hate/threatening" to Category.HATE,
			"harassment" to Category.BULLYING,
			"harassment/threatening" to Category.BULLYING,
			"violence" to Category.VIOLENCE,
			"violence/graphic" to Category.VIOLENCE,
			"illicit" to Category.WEAPONS_DRUGS,
			"illicit/violent" to Category.WEAPONS_DRUGS,
		)
	}
}
