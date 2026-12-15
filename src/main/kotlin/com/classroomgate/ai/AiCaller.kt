package com.classroomgate.ai

import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Duration
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Future
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** The result of one AI call. Neither variant prints the reply text (non-negotiable 5). */
sealed interface AiResult {
	class Reply(val text: String) : AiResult {
		override fun toString(): String = "Reply(length=${text.length})"
	}

	/** [errorType] is the exception's simple class name, for example `TimeoutException`. */
	data class Failed(val errorType: String) : AiResult
}

/**
 * Calls the [AiProvider] with a time limit on a bounded pool. Fail closed (D3): a timeout, a full pool or any
 * exception gives [AiResult.Failed], so the caller never has an unchecked reply. [ask] never throws.
 * Logs the error type only, never the prompt or the reply.
 */
class AiCaller(private val provider: AiProvider, private val timeout: Duration) : AutoCloseable {

	private val log = LoggerFactory.getLogger(javaClass)
	private val pool = boundedPool()

	fun ask(prompt: String): AiResult {
		var future: Future<String>? = null
		return try {
			future = pool.submit(Callable { provider.reply(prompt) })
			AiResult.Reply(future.get(timeout.toMillis(), TimeUnit.MILLISECONDS))
		} catch (e: Throwable) {
			future?.cancel(true)
			if (e is InterruptedException) Thread.currentThread().interrupt()
			val cause = if (e is ExecutionException) e.cause ?: e else e
			log.warn("ai call failed type={}", cause.javaClass.simpleName)
			AiResult.Failed(cause.javaClass.simpleName)
		}
	}

	override fun close() {
		pool.shutdownNow()
	}

	private companion object {
		const val THREADS = 16
		const val QUEUE = 256

		fun boundedPool(): ThreadPoolExecutor {
			val count = AtomicInteger()
			return ThreadPoolExecutor(
				THREADS, THREADS, 30, TimeUnit.SECONDS, ArrayBlockingQueue(QUEUE),
				{ task -> Thread(task, "ai-call-${count.incrementAndGet()}").apply { isDaemon = true } },
				ThreadPoolExecutor.AbortPolicy(),
			).apply { allowCoreThreadTimeOut(true) }
		}
	}
}

@Configuration(proxyBeanMethods = false)
class AiConfig {

	/** The AI call limit (task 5): 3 seconds. */
	@Bean(destroyMethod = "close")
	fun aiCaller(provider: AiProvider): AiCaller = AiCaller(provider, Duration.ofSeconds(3))
}
