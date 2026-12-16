package com.classroomgate.items

import com.classroomgate.ai.AiCaller
import com.classroomgate.ai.AiResult
import com.classroomgate.auth.Access
import com.classroomgate.auth.CurrentUser
import com.classroomgate.gate.Category
import com.classroomgate.gate.GateInput
import com.classroomgate.gate.Kind
import com.classroomgate.gate.Layer
import com.classroomgate.gate.Messages
import com.classroomgate.gate.Outcome
import com.classroomgate.gate.Policy
import com.classroomgate.gate.SafetyGate
import com.classroomgate.gate.SafetyLevel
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
	private val messages = gatePolicy.messages

	/** A student's prompt. The caller has checked the role and that [text] is not blank. */
	fun submit(studentId: UUID, httpSessionId: String, text: String): PromptItem {
		val student = students.findByIdOrNull(studentId) ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED)
		val schoolClass = classes.findByIdOrNull(student.classId) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
		val session = sessionKey(httpSessionId)
		// Teacher controls come first: no gate check and no AI call (a blocked prompt is not counted by the limits).
		controlBlock(schoolClass.aiEnabled, student.aiPaused)?.let { return blockedByTeacher(student, session, text, it) }
		val names = knownNames(schoolClass)
		val verdict = gate.check(GateInput(Kind.PROMPT, text, student.id, session, names, schoolClass.safetyLevel))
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
		return if (status == ItemStatus.SENDING) deliver(item, names, schoolClass.safetyLevel) else item
	}

	private fun controlBlock(classAiEnabled: Boolean, studentPaused: Boolean): ControlBlock? = when {
		!classAiEnabled -> ControlBlock.CLASS_OFF
		studentPaused -> ControlBlock.PAUSED
		else -> null
	}

	/** The same order as `/api/me`'s `aiMessage`: the class switch wins over a pause. */
	private enum class ControlBlock(val reason: String) {
		CLASS_OFF("AI off for the class"),
		PAUSED("paused by teacher"),
	}

	private fun blockedByTeacher(student: Student, session: String, text: String, control: ControlBlock): PromptItem {
		val message = when (control) {
			ControlBlock.CLASS_OFF -> messages.classOff()
			ControlBlock.PAUSED -> messages.paused()
		}
		val verdict = Verdict(
			Outcome.BLOCK, Severity.NONE, false, Category.TEACHER_CONTROL, Layer.TEACHER, control.reason, message, emptySet(),
		)
		val item = store.save(newItem(student, session, text, ItemStatus.BLOCKED, verdict))
		log.info("prompt blocked by teacher control itemId={} studentId={} classId={} control={}", item.id, student.id, student.classId, control)
		return item
	}

	/**
	 * A new item for [student]'s prompt with the verdict on it; the tags are stored sorted and comma-separated.
	 * The gate has already checked the full [text]; only the first part of an over-long prompt is stored.
	 */
	private fun newItem(student: Student, session: String, text: String, status: ItemStatus, verdict: Verdict): PromptItem {
		val now = ItemStore.now()
		return PromptItem(
			id = UUID.randomUUID(),
			studentId = student.id,
			classId = student.classId,
			sessionId = session,
			promptText = storedText(text),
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

	/**
	 * At most the prompt length limit plus "…": a prompt over the limit is blocked as TOO_LONG, so the rest is
	 * never needed, and the database never holds an unbounded text. Counted in code points, as the gate's limit
	 * is, so a prompt the gate allows is always stored (and sent to the AI) whole.
	 */
	private fun storedText(text: String): String {
		val max = gatePolicy.limits.promptMaxChars
		if (text.codePointCount(0, text.length) <= max) return text
		return text.substring(0, text.offsetByCodePoints(0, max)) + "…"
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
		val owningClass = schoolClass ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
		// The teacher decided on this item's category: its reply is not flagged again for it (D35). This item only.
		return deliver(
			reload(item.id), knownNames(owningClass), owningClass.safetyLevel,
			keepSupport = gaveSupport(item), teacherAllowed = item.category,
		)
	}

	/**
	 * The prompt's verdict gave the student the support message (an urgent self-harm finding, D3, also when it was
	 * not the winning one). [item] is read before the teacher's move, which clears the message.
	 */
	private fun gaveSupport(item: PromptItem): Boolean =
		(item.urgent && item.category == Category.SELF_HARM) || item.studentMessage?.contains(messages.support()) == true

	/** The teacher blocks a flagged prompt, or a sent item after the fact. */
	fun block(user: CurrentUser, itemId: UUID, remark: String?): PromptItem {
		val item = ownedItem(user, itemId)
		// A student in crisis never sees only the block text (D3): the support message stays after it.
		val message = if (gaveSupport(item)) messages.teacherBlocked() + " " + messages.support() else messages.teacherBlocked()
		val moved = store.teacherMove(
			item.id, user.id, ActionType.BLOCK, setOf(ItemStatus.WAITING_FOR_TEACHER, ItemStatus.SENT), ItemStatus.BLOCKED,
			message, remark.orNullIfBlank(),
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

	/**
	 * The student asks to publish their own sent prototype (D41). 403 for a teacher; 404 when the item does not exist
	 * or is another student's; 409 when it is not sent or not a prototype. The class switch and a pause do not stop
	 * it: publishing sends nothing to the AI.
	 */
	fun requestPublish(user: CurrentUser, itemId: UUID): PromptItem {
		access.requireStudent(user)
		val item = items.findByIdOrNull(itemId)?.takeIf { it.studentId == user.id } ?: run {
			log.info("access denied userId={} itemId={} outcome=not_own_item", user.id, itemId)
			throw ResponseStatusException(HttpStatus.NOT_FOUND)
		}
		if (!store.requestPublish(item.id)) publishConflict(item, "PUBLISH_REQUEST")
		log.info("publish requested itemId={} studentId={} state={}", item.id, user.id, PublishState.REQUESTED)
		return reload(item.id)
	}

	/** The teacher publishes a requested item (D41). Like [requestPublish], the AI controls do not stop it. */
	fun publish(user: CurrentUser, itemId: UUID): PromptItem =
		teacherPublishMove(user, itemId, ActionType.PUBLISH, PublishState.PUBLISHED, null)

	/** The teacher says "not yet": the requested item is a prototype again, with an optional remark (D41). */
	fun keepPrototype(user: CurrentUser, itemId: UUID, remark: String?): PromptItem =
		teacherPublishMove(user, itemId, ActionType.KEEP_PROTOTYPE, PublishState.PROTOTYPE, remark.orNullIfBlank())

	private fun teacherPublishMove(user: CurrentUser, itemId: UUID, action: ActionType, to: PublishState, remark: String?): PromptItem {
		val item = ownedItem(user, itemId)
		if (!store.teacherPublishMove(item.id, user.id, action, to, remark)) publishConflict(item, action.name)
		log.info("teacher action itemId={} teacherId={} action={} state={}", item.id, user.id, action, to)
		return reload(item.id)
	}

	private fun publishConflict(item: PromptItem, action: String): Nothing {
		log.info(
			"publish move rejected itemId={} action={} status={} state={} outcome=wrong_state",
			item.id, action, item.status, item.publishState,
		)
		throw ResponseStatusException(HttpStatus.CONFLICT)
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
	 * With [keepSupport] the student keeps the support message, alone next to a sent reply or after the block text (D3).
	 * [level] is the class's safety level (D31), read when the reply is checked.
	 */
	private fun deliver(
		item: PromptItem,
		names: Set<String>,
		level: SafetyLevel,
		keepSupport: Boolean = false,
		teacherAllowed: Category? = null,
	): PromptItem {
		val message: String?
		when (val result = ai.ask(item.promptText)) {
			is AiResult.Failed -> {
				val verdict = gatePolicy.gateErrorVerdict("ai", result.errorType)
				item.status = ItemStatus.BLOCKED
				message = verdict.studentMessage
				item.setReplyVerdict(verdict)
			}
			is AiResult.Reply -> {
				val verdict = gate.check(GateInput(Kind.REPLY, result.text, item.studentId, item.sessionId, names, level, teacherAllowed))
				item.replyText = result.text
				item.setReplyVerdict(verdict)
				if (verdict.outcome == Outcome.ALLOW) {
					item.status = ItemStatus.SENT
					message = null
				} else {
					item.status = ItemStatus.REPLY_BLOCKED
					message = messages.replyBlocked()
				}
			}
		}
		item.studentMessage = if (keepSupport) listOfNotNull(message, messages.support()).joinToString(" ") else message
		item.updatedAt = ItemStore.now()
		val saved = store.save(item)
		log.info(
			"reply checked itemId={} outcome={} category={} layer={} urgent={} status={}",
			saved.id, saved.replyOutcome, saved.replyCategory, saved.replyLayer, saved.replyUrgent, saved.status,
		)
		return saved
	}

	private fun PromptItem.setReplyVerdict(verdict: Verdict) {
		replyOutcome = verdict.outcome
		replyCategory = verdict.category
		replyLayer = verdict.layer
		replyReason = verdict.teacherReason
		replyUrgent = verdict.urgent
		replySeverity = verdict.severity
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
		/**
		 * The fallback when the AI's reply was stopped (D5: general words, no reason). The text the student sees is
		 * `message.reply-blocked` in `policy/gate.properties`.
		 */
		const val REPLY_BLOCKED_MESSAGE = Messages.FALLBACK_REPLY_BLOCKED

		/** The fallback when the teacher blocks an item; the text is `message.teacher.blocked` in `policy/gate.properties`. */
		const val TEACHER_BLOCKED_MESSAGE = Messages.FALLBACK_TEACHER_BLOCKED

		/**
		 * The session key the item and the gate use: a SHA-256 hash of the HTTP session id, so the database never
		 * holds a live session id.
		 */
		fun sessionKey(httpSessionId: String): String =
			HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(httpSessionId.toByteArray()))
	}
}
