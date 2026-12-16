package com.classroomgate.ai

/**
 * The AI model behind the safety gate. Only a prompt the gate (or the teacher) allowed reaches it, and its reply
 * goes through the gate again before the student sees it (non-negotiable 3). Call it through [AiCaller], which adds
 * the time limit and fails closed.
 */
fun interface AiProvider {
	fun reply(prompt: String): String
}
