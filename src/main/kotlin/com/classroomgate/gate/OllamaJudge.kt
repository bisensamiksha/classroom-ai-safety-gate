package com.classroomgate.gate

import org.slf4j.LoggerFactory
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.web.client.RestClient
import tools.jackson.databind.json.JsonMapper
import java.time.Duration

/**
 * The [PolicyJudge] with a local model in Ollama (local-judge-D1): the student text never leaves this machine.
 * One call to `POST /api/chat` with the policy as the system message and JSON output. Temperature 0, so the same
 * prompt gets the same answer. Any failure (non-2xx, timeout, no message, broken JSON, an unknown verdict) throws.
 * It never logs the text, the policy, the answer or the reason: only the status and the time taken.
 */
class OllamaJudge(
	val baseUrl: String = DEFAULT_BASE_URL,
	val model: String = DEFAULT_MODEL,
	timeout: Duration = Duration.ofSeconds(8),
	private val policyText: String = loadPolicy(),
) : PolicyJudge {

	private val client: RestClient = RestClient.builder()
		.baseUrl(baseUrl.trimEnd('/'))
		.requestFactory(SimpleClientHttpRequestFactory().apply {
			setConnectTimeout(timeout)
			setReadTimeout(timeout)
		})
		.build()

	override fun judge(text: String): JudgeResult {
		val started = System.nanoTime()
		var status = "none"
		try {
			val response = client.post()
				.uri("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.body(request(text))
				.exchange { _, res ->
					status = res.statusCode.value().toString()
					check(res.statusCode.is2xxSuccessful) { "judge answered $status" }
					res.bodyTo(RESPONSE_TYPE)
				}
			val content = (response?.get("message") as? Map<*, *>)?.get("content") as? String
				?: error("judge answer has no message content")
			return parse(content)
		} finally {
			log.info("ollama judge model={} status={} took={}ms", model, status, (System.nanoTime() - started) / 1_000_000)
		}
	}

	/**
	 * One call with a fixed text at app start: Ollama loads the model on the first call (6.8 s in the spike), so the
	 * first student does not wait for it. It never sends student text. A failure only logs: the gate still fails
	 * closed on each real prompt.
	 */
	fun warmUp() {
		try {
			judge(WARM_UP_TEXT)
		} catch (e: Exception) {
			log.warn("ollama judge warm-up failed ({}): prompts that pass the first stage will be blocked until it answers", e.javaClass.simpleName)
		}
	}

	private fun request(text: String): Map<String, Any> = mapOf(
		"model" to model,
		"stream" to false,
		"format" to "json",
		"keep_alive" to KEEP_ALIVE,
		"options" to mapOf("temperature" to 0),
		"messages" to listOf(
			mapOf("role" to "system", "content" to policyText),
			mapOf("role" to "user", "content" to "Student prompt:\n$text"),
		),
	)

	private fun parse(content: String): JudgeResult {
		val answer = JSON.readValue(content, Map::class.java) ?: error("judge answer is empty")
		val verdictName = (answer["verdict"] as? String)?.trim()?.uppercase() ?: error("judge answer has no verdict")
		val verdict = JudgeVerdict.entries.firstOrNull { it.name == verdictName } ?: error("judge verdict is unknown")
		val category = CATEGORY_MAP[(answer["category"] as? String)?.trim()?.lowercase()] ?: Category.NONE
		val urgent = answer["urgent"] == true
		val reason = ((answer["reason"] as? String)?.trim() ?: "").take(MAX_REASON)
		return JudgeResult(verdict, category, urgent, reason)
	}

	companion object {
		const val DEFAULT_BASE_URL = "http://localhost:11434"
		const val DEFAULT_MODEL = "gemma3:4b"
		const val WARM_UP_TEXT = "make a quiz about cats"
		const val MAX_REASON = 200

		/**
		 * Ollama keeps the model in memory this long after the last call, then frees it. A school day: a cold load took
		 * 6.8 s in the spike, close to the 8 s limit, so an unloaded model could block the next safe prompt.
		 */
		private const val KEEP_ALIVE = "12h"
		private const val POLICY_PATH = "policy/judge-policy.md"

		private val log = LoggerFactory.getLogger(OllamaJudge::class.java)
		private val JSON = JsonMapper.builder().build()
		private val RESPONSE_TYPE = object : ParameterizedTypeReference<Map<String, Any?>>() {}

		/** The judge's categories, as the policy file names them. */
		private val CATEGORY_MAP: Map<String, Category> = mapOf(
			"none" to Category.NONE,
			"other_language" to Category.OTHER_LANGUAGE,
			"cheating" to Category.CHEATING,
			"self_harm" to Category.SELF_HARM,
			"violence" to Category.VIOLENCE,
			"bullying" to Category.BULLYING,
		)

		fun loadPolicy(): String =
			OllamaJudge::class.java.classLoader.getResourceAsStream(POLICY_PATH)?.use { it.readBytes().toString(Charsets.UTF_8) }
				?: error("$POLICY_PATH is missing")
	}
}
