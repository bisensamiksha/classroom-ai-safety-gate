package com.classroomgate

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private const val THREADS = 16
private const val QUEUE = 256

/**
 * A fixed number of daemon threads (named `<name>-<n>`) and a bounded queue; a full pool rejects, and the caller
 * fails closed (D3). Used by the safety gate and the AI call.
 */
internal fun boundedDaemonPool(name: String): ThreadPoolExecutor {
	val count = AtomicInteger()
	return ThreadPoolExecutor(
		THREADS, THREADS, 30, TimeUnit.SECONDS, ArrayBlockingQueue(QUEUE),
		{ task -> Thread(task, "$name-${count.incrementAndGet()}").apply { isDaemon = true } },
		ThreadPoolExecutor.AbortPolicy(),
	).apply { allowCoreThreadTimeOut(true) }
}
