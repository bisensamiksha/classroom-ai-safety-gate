package com.classroomgate.gate

/**
 * Step 6, the second stage (local-judge-D1): a language model reads a prompt that the first stage allowed and judges
 * it against our written classroom policy (`policy/judge-policy.md`). It gets only the scrubbed text. Any failure
 * throws, and the gate fails closed (D3). The gate uses the answer only to make the verdict stricter (local-judge-D3).
 */
fun interface PolicyJudge {
	fun judge(text: String): JudgeResult
}

enum class JudgeVerdict { ALLOW, FLAG, BLOCK, REWRITE }

/**
 * The judge's answer. [reason] is one sentence for the teacher, written by the model, at most 200 characters.
 * The model's confidence is not kept: it is not calibrated (the spike gave 0.95 for nearly every case).
 */
data class JudgeResult(val verdict: JudgeVerdict, val category: Category, val urgent: Boolean, val reason: String) {
	/** Never the reason: it can describe the prompt, and the prompt is student data (non-negotiable 5). */
	override fun toString(): String = "JudgeResult(verdict=$verdict, category=$category, urgent=$urgent)"
}
