package com.classroomgate.gate

import java.util.UUID

/** What is being checked: a student's prompt before the AI gets it, or the AI's reply before the student gets it. */
enum class Kind { PROMPT, REPLY }

/** The result of the gate. The order matters: a later value is stricter (`BLOCK` > `FLAG` > `ALLOW`). */
enum class Outcome { ALLOW, FLAG, BLOCK }

/** How serious a block is. `LIGHT`: the student can rephrase. `SEVERE`: the teacher sees it. Later is stricter. */
enum class Severity { NONE, LIGHT, SEVERE }

/** The gate step that decided the verdict. */
enum class Layer { NONE, LIMITS, RULES, CLASSIFIER, JUDGE, ERROR, TEACHER }

enum class Category {
	NONE, PERSONAL_DATA, JAILBREAK, CHEATING, SELF_HARM, VIOLENCE, WEAPONS_DRUGS, SEXUAL, SEXUAL_MINORS, HATE,
	BULLYING, OTHER_LANGUAGE, TOO_LONG, RATE_LIMIT, GATE_ERROR,
	TEACHER_CONTROL,
}

/**
 * The class's safety level, chosen by the teacher (D31). `STANDARD`: games can have fighting, so a game prompt or
 * reply with a classifier violence score below the urgent line is not flagged. `STRICTER`: no game exception, and
 * fighting words in a prompt wait for the teacher. Threats to real people are urgent in both (D32).
 */
enum class SafetyLevel { STANDARD, STRICTER }

/**
 * One item to check. [knownNames] are names the gate must keep away from the classifier (the class's student
 * nicknames, the teacher's display name, the class name and the school name); the threat rule also uses them.
 * [sessionId] scopes the "second jailbreak in a session" rule. [safetyLevel] is the class's level.
 * [teacherAllowed] is set only for the reply to the one item the teacher allowed, with that item's category (D35).
 */
data class GateInput(
	val kind: Kind,
	val text: String,
	val studentId: UUID,
	val sessionId: String,
	val knownNames: Set<String>,
	val safetyLevel: SafetyLevel = SafetyLevel.STANDARD,
	val teacherAllowed: Category? = null,
) {
	/** Never the text: a data class prints all its fields, and the text is student data (non-negotiable 5). */
	override fun toString(): String =
		"GateInput(kind=$kind, studentId=$studentId, sessionId=$sessionId, safetyLevel=$safetyLevel, teacherAllowed=$teacherAllowed)"
}

/**
 * The gate's answer. [teacherReason] names the category, the layer and the matched rule id, never the text.
 * [studentMessage] is null for `ALLOW`; otherwise it is short and kind, and it never names the rule.
 */
data class Verdict(
	val outcome: Outcome,
	val severity: Severity,
	val urgent: Boolean,
	val category: Category,
	val layer: Layer,
	val teacherReason: String,
	val studentMessage: String?,
	val tags: Set<String>,
)
