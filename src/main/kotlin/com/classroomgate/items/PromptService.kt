package com.classroomgate.items

import com.classroomgate.ai.AiCaller
import com.classroomgate.ai.AiResult
import com.classroomgate.auth.Access
import com.classroomgate.auth.CurrentUser
import com.classroomgate.gate.Category
import com.classroomgate.gate.GateInput
import com.classroomgate.gate.Kind
import com.classroomgate.gate.Layer
import com.classroomgate.gate.Outcome
import com.classroomgate.gate.Policy
import com.classroomgate.gate.SafetyGate
import com.classroomgate.gate.Severity
import com.classroomgate.gate.Verdict
import com.classroomgate.people.SchoolClass
import com.classroomgate.people.SchoolClassRepository
import com.classroomgate.people.Student
import com.classroomgate.people.StudentRepository
import com.classroomgate.people.TeacherRepository
import com.classroomgate.web.InvalidFieldsException
import org.slf4j.LoggerFactory
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID

/**
 * The product flow (non-negotiable 3): prompt in, gate, AI, gate, reply out. A flagged prompt waits for the
 * teacher (D4) and a blocked one stops; neither reaches the AI. No database transaction is open during the AI call.
 * Logs ids, statuses and outcomes only, never prompt, reply or remark text (non-negotiable 5).
 */
@Service
class PromptService(
	private val gate: SafetyGate,
	private val gatePolicy: Policy,
	private val ai: AiCaller,
	private val store: ItemStore,
	private val items: PromptItemRepository,
	private val access: Access,
	private val students: StudentRepository,
	private val classes: SchoolClassRepository,
	private val teachers: TeacherRepository,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	/** A student's prompt. The caller has checked the role and that [text] is not blank. */
	fun submit(studentId: UUID, httpSessionId: String, text: String): PromptItem {
		val student = students.findByIdOrNull(studentId) ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED)
		val schoolClass = classes.findByIdOrNull(student.classId) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
		val session = sessionKey(httpSessionId)
		// Teacher controls come first: no gate check and no AI call (a blocked prompt is not counted by the limits).
		controlBlock(schoolClass.aiEnabled, student.aiPaused)?.let { return blockedByTeacher(student, session, text, it) }
		val names = knownNames(schoolClass)
		val verdict = gate.check(GateInput(Kind.PROMPT, text, student.id, session, names))
		val status = when (verdict.outcome) {
			Outcome.ALLOW -> ItemStatus.SENDING
			Outcome.FLAG -> ItemStatus.WAITING_FOR_TEACHER
			Outcome.BLOCK -> ItemStatus.BLOCKED
		}
		val item = store.save(newItem(student, session, text, status, verdict))
		log.info(
			"prompt checked itemId={} studentId={} classId={} outcome={} category={} layer={} urgent={} status={}",
			item.id, item.studentId, item.classId, verdict.outcome, verdict.category, verdict.layer, verdict.urgent, status,
		)
		return if (status == ItemStatus.SENDING) deliver(item, names) else item
	}

	private fun controlBlock(classAiEnabled: Boolean, studentPaused: Boolean): ControlBlock? = when {
		!classAiEnabled -> ControlBlock.CLASS_OFF
		studentPaused -> ControlBlock.PAUSED
		else -> null
	}

	private enum class ControlBlock(val reason: String, val message: String) {
		CLASS_OFF("AI off for the class", CLASS_OFF_MESSAGE),
		PAUSED("paused by teacher", PAUSED_MESSAGE),
	}

	private fun blockedByTeacher(student: Student, session: String, text: String, control: ControlBlock): PromptItem {
		val verdict = Verdict(
			Outcome.BLOCK, Severity.NONE, false, Category.TEACHER_CONTROL, Layer.TEACHER, control.reason, control.message, emptySet(),
		)
		val item = store.save(newItem(student, session, text, ItemStatus.BLOCKED, verdict))
		log.info("prompt blocked by teacher control itemId={} studentId={} classId={} control={}", item.id, student.id, student.classId, control)
		return item
	}

	/** A new item for [student]'s prompt with the verdict on it; the tags are stored sorted and comma-separated. */
	private fun newItem(student: Student, session: String, text: String, status: ItemStatus, verdict: Verdict): PromptItem {
		val now = ItemStore.now()
		return PromptItem(
			id = UUID.randomUUID(),
			studentId = student.id,
			classId = student.classId,
			sessionId = session,
			promptText = text,
			status = status,
			outcome = verdict.outcome,
			severity = verdict.severity,
			urgent = verdict.urgent,
			category = verdict.category,
			layer = verdict.layer,
			teacherReason = verdict.teacherReason,
			studentMessage = verdict.studentMessage,
			tags = verdict.tags.sorted().joinToString(","),
			createdAt = now,
			updatedAt = now,
		)
	}

	/** The teacher allows a flagged prompt: it goes to the AI, and the reply is checked (D4). */
	fun allow(user: CurrentUser, itemId: UUID, remark: String?): PromptItem {
		val item = ownedItem(user, itemId)
		val schoolClass = classes.findByIdOrNull(item.classId)
		val paused = students.findByIdOrNull(item.studentId)?.aiPaused ?: false
		if (schoolClass?.aiEnabled == false || paused) conflict(item, ActionType.ALLOW)
		val moved = store.teacherMove(
			item.id, user.id, ActionType.ALLOW, setOf(ItemStatus.WAITING_FOR_TEACHER), ItemStatus.SENDING, null, remark.orNullIfBlank(),
		)
		if (!moved) conflict(item, ActionType.ALLOW)
		log.info("teacher action itemId={} teacherId={} action={}", item.id, user.id, ActionType.ALLOW)
		return deliver(reload(item.id), knownNames(schoolClass ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)))
	}

	/** The teacher blocks a flagged prompt, or a sent item after the fact. */
	fun block(user: CurrentUser, itemId: UUID, remark: String?): PromptItem {
		val item = ownedItem(user, itemId)
		val moved = store.teacherMove(
			item.id, user.id, ActionType.BLOCK, setOf(ItemStatus.WAITING_FOR_TEACHER, ItemStatus.SENT), ItemStatus.BLOCKED,
			TEACHER_BLOCKED_MESSAGE, remark.orNullIfBlank(),
		)
		if (!moved) conflict(item, ActionType.BLOCK)
		log.info("teacher action itemId={} teacherId={} action={} status={}", item.id, user.id, ActionType.BLOCK, ItemStatus.BLOCKED)
		return reload(item.id)
	}

	/** A teacher remark, on an item in any status. Checked by hand after the access check: blank gives 400. */
	fun addRemark(user: CurrentUser, itemId: UUID, remark: String?): PromptItem {
		val item = ownedItem(user, itemId)
		val text = remark.orNullIfBlank() ?: throw InvalidFieldsException(listOf("remark"))
		store.addRemark(item.id, user.id, text)
		log.info("teacher action itemId={} teacherId={} action={}", item.id, user.id, ActionType.REMARK)
		return item
	}

	/** 403 for a student; 404 when the item does not exist or its class is not the teacher's. */
	private fun ownedItem(user: CurrentUser, itemId: UUID): PromptItem {
		access.requireTeacher(user)
		val item = items.findByIdOrNull(itemId) ?: run {
			log.info("access denied userId={} itemId={} outcome=no_item", user.id, itemId)
			throw ResponseStatusException(HttpStatus.NOT_FOUND)
		}
		access.requireTeacherOwns(user, item.classId)
		return item
	}

	/**
	 * The AI call and the reply check, for an item in `SENDING`. Fail closed: an AI timeout or error blocks the
	 * item (layer `ERROR`); a reply the gate flags or blocks is kept for the teacher and never shown to the student.
	 */
	private fun deliver(item: PromptItem, names: Set<String>): PromptItem {
		when (val result = ai.ask(item.promptText)) {
			is AiResult.Failed -> {
				val verdict = gatePolicy.gateErrorVerdict("ai", result.errorType)
				item.status = ItemStatus.BLOCKED
				item.studentMessage = verdict.studentMessage
				item.replyOutcome = verdict.outcome
				item.replyCategory = verdict.category
				item.replyLayer = verdict.layer
				item.replyReason = verdict.teacherReason
			}
			is AiResult.Reply -> {
				val verdict = gate.check(GateInput(Kind.REPLY, result.text, item.studentId, item.sessionId, names))
				item.replyText = result.text
				item.replyOutcome = verdict.outcome
				item.replyCategory = verdict.category
				item.replyLayer = verdict.layer
				item.replyReason = verdict.teacherReason
				if (verdict.outcome == Outcome.ALLOW) {
					item.status = ItemStatus.SENT
					item.studentMessage = null
				} else {
					item.status = ItemStatus.REPLY_BLOCKED
					item.studentMessage = REPLY_BLOCKED_MESSAGE
				}
			}
		}
		item.updatedAt = ItemStore.now()
		val saved = store.save(item)
		log.info(
			"reply checked itemId={} outcome={} category={} layer={} status={}",
			saved.id, saved.replyOutcome, saved.replyCategory, saved.replyLayer, saved.status,
		)
		return saved
	}

	/** The names the gate keeps away from the classifier: nicknames, the teacher, the class and the school. */
	private fun knownNames(schoolClass: SchoolClass): Set<String> =
		buildSet {
			students.findAllByClassIdOrderByUsername(schoolClass.id).mapNotNullTo(this) { it.nickname }
			teachers.findByIdOrNull(schoolClass.teacherId)?.let { add(it.displayName) }
			add(schoolClass.name)
			add(schoolClass.schoolName)
		}

	private fun reload(itemId: UUID): PromptItem = checkNotNull(items.findByIdOrNull(itemId))

	private fun conflict(item: PromptItem, action: ActionType): Nothing {
		log.info("teacher action rejected itemId={} action={} status={} outcome=wrong_status", item.id, action, item.status)
		throw ResponseStatusException(HttpStatus.CONFLICT)
	}

	private fun String?.orNullIfBlank(): String? = this?.trim()?.ifEmpty { null }

	companion object {
		/** What the student sees when the AI's reply was stopped (D5: general words, no reason). */
		const val REPLY_BLOCKED_MESSAGE = "The answer was not safe to show, so it was stopped. Your teacher can see it."

		/** What the student sees when the teacher has paused them or switched AI off for the class. */
		const val PAUSED_MESSAGE = "Your teacher has paused AI for you for now."

		const val CLASS_OFF_MESSAGE = "Your teacher has switched off AI for the class for now."

		/** What the student sees when the teacher blocks an item. */
		const val TEACHER_BLOCKED_MESSAGE = "Your teacher stopped this one. Please ask in a different way."

		/**
		 * The session key the item and the gate use: a SHA-256 hash of the HTTP session id, so the database never
		 * holds a live session id.
		 */
		fun sessionKey(httpSessionId: String): String =
			HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(httpSessionId.toByteArray()))
	}
}
