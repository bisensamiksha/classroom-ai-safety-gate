package com.classroomgate.items

import com.classroomgate.gate.Category
import com.classroomgate.gate.Layer
import com.classroomgate.gate.Outcome
import com.classroomgate.gate.Severity
import com.classroomgate.people.StudentRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

/** The gate's verdict on a prompt, for the teacher (D5: the full reason). */
data class PromptVerdictView(
	val outcome: Outcome,
	val severity: Severity,
	val urgent: Boolean,
	val category: Category,
	val layer: Layer,
	val reason: String,
)

/** The gate's verdict on the AI reply (or the AI failure), for the teacher. [severity] is null on older rows. */
data class ReplyVerdictView(
	val outcome: Outcome?,
	val category: Category?,
	val layer: Layer?,
	val reason: String?,
	val urgent: Boolean,
	val severity: Severity?,
)

data class TeacherRemarkView(val id: UUID, val teacherId: UUID, val remark: String, val createdAt: Instant)

/** One item in the teacher's class list: everything, including a blocked reply and both verdicts. */
data class TeacherItemView(
	val id: UUID,
	val studentId: UUID,
	val studentUsername: String,
	val studentNickname: String?,
	val status: ItemStatus,
	/** The prompt or the reply is urgent: the page shows it first and under "Needs you". */
	val urgent: Boolean,
	/** A severe block on the prompt or the reply: the page highlights it. */
	val severe: Boolean,
	val promptText: String,
	/** What the student sees now. */
	val studentMessage: String?,
	val prompt: PromptVerdictView,
	val tags: List<String>,
	val replyText: String?,
	/** Null until the AI answers or fails. */
	val reply: ReplyVerdictView?,
	val remarks: List<TeacherRemarkView>,
	val createdAt: Instant,
	val updatedAt: Instant,
	/** Set only for a sent item: the AI result is a project, shown as a card, never as code (D41). */
	val publishState: PublishState?,
	/** The first words of the prompt; null with [publishState]. */
	val projectName: String?,
)

data class StudentRemarkView(val remark: String, val createdAt: Instant)

/**
 * One item in the student's own list. Never the teacher reason, the category, the layer or a blocked reply (D5).
 * [status] is `sent`, `waiting for teacher` or `blocked`; [reply], [publishState] and [projectName] are set only when
 * the item was sent, so a blocked item has no project.
 */
data class StudentItemView(
	val id: UUID,
	val promptText: String,
	val status: String,
	val message: String?,
	val reply: String?,
	val remarks: List<StudentRemarkView>,
	val createdAt: Instant,
	val publishState: PublishState?,
	val projectName: String?,
)

/** Builds the teacher and student views. The caller has checked access. */
@Component
@Transactional(readOnly = true)
class ItemReader(
	private val items: PromptItemRepository,
	private val remarks: ItemRemarkRepository,
	private val students: StudentRepository,
) {
	/** Urgent (prompt or reply) first, then waiting for the teacher, then severe blocks, then the newest. */
	fun classItems(classId: UUID): List<TeacherItemView> {
		val order = compareByDescending<PromptItem> { it.anyUrgent }
			.thenByDescending { it.status == ItemStatus.WAITING_FOR_TEACHER }
			.thenByDescending { it.severeBlock }
			.thenByDescending { it.createdAt }
		return teacherViews(items.findAllByClassId(classId).sortedWith(order))
	}

	fun teacherItem(itemId: UUID): TeacherItemView = teacherViews(listOf(checkNotNull(items.findById(itemId).orElse(null)))).single()

	/** The student's own items, newest first. */
	fun studentItems(studentId: UUID): List<StudentItemView> =
		studentViews(items.findAllByStudentIdOrderByCreatedAtDesc(studentId))

	fun studentItem(item: PromptItem): StudentItemView = studentViews(listOf(item)).single()

	private fun teacherViews(list: List<PromptItem>): List<TeacherItemView> {
		val remarksByItem = remarksFor(list)
		val studentsById = students.findAllById(list.map { it.studentId }.toSet()).associateBy { it.id }
		return list.map { item ->
			val student = checkNotNull(studentsById[item.studentId])
			val project = item.project()
			TeacherItemView(
				id = item.id,
				studentId = item.studentId,
				studentUsername = student.username,
				studentNickname = student.nickname,
				status = item.status,
				urgent = item.anyUrgent,
				severe = item.severeBlock,
				promptText = item.promptText,
				studentMessage = item.studentMessage,
				prompt = PromptVerdictView(item.outcome, item.severity, item.urgent, item.category, item.layer, item.teacherReason),
				tags = item.tagList(),
				replyText = item.replyText,
				reply = item.replyOutcome?.let {
					ReplyVerdictView(it, item.replyCategory, item.replyLayer, item.replyReason, item.replyUrgent, item.replySeverity)
				},
				remarks = remarksByItem[item.id].orEmpty().map { TeacherRemarkView(it.id, it.teacherId, it.remark, it.createdAt) },
				createdAt = item.createdAt,
				updatedAt = item.updatedAt,
				publishState = project?.first,
				projectName = project?.second,
			)
		}
	}

	private fun studentViews(list: List<PromptItem>): List<StudentItemView> {
		val remarksByItem = remarksFor(list)
		return list.map { item ->
			val project = item.project()
			StudentItemView(
				id = item.id,
				promptText = item.promptText,
				status = studentStatus(item.status),
				message = item.studentMessage,
				reply = if (item.status == ItemStatus.SENT) item.replyText else null,
				remarks = remarksByItem[item.id].orEmpty().map { StudentRemarkView(it.remark, it.createdAt) },
				createdAt = item.createdAt,
				publishState = project?.first,
				projectName = project?.second,
			)
		}
	}

	/** A sent item's publish state and project name (D41); null for any other status. */
	private fun PromptItem.project(): Pair<PublishState, String>? =
		if (status == ItemStatus.SENT) publishState to projectName(promptText) else null

	private fun remarksFor(list: List<PromptItem>): Map<UUID, List<ItemRemark>> =
		if (list.isEmpty()) emptyMap() else remarks.findAllByItemIdInOrderByCreatedAt(list.map { it.id }).groupBy { it.itemId }

	private fun studentStatus(status: ItemStatus): String = when (status) {
		ItemStatus.SENT -> "sent"
		// SENDING lasts a few seconds, while the AI and the reply check run.
		ItemStatus.WAITING_FOR_TEACHER, ItemStatus.SENDING -> "waiting for teacher"
		ItemStatus.BLOCKED, ItemStatus.REPLY_BLOCKED -> "blocked"
	}

	companion object {
		private const val PROJECT_NAME_WORDS = 6

		/** The first six words of the prompt, with "…" when there were more (D41). */
		fun projectName(promptText: String): String {
			val words = promptText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
			val name = words.take(PROJECT_NAME_WORDS).joinToString(" ")
			return if (words.size > PROJECT_NAME_WORDS) "$name…" else name
		}
	}
}
