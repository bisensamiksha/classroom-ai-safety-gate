package com.classroomgate.items

import com.classroomgate.gate.Category
import com.classroomgate.gate.Layer
import com.classroomgate.gate.Outcome
import com.classroomgate.gate.Severity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

/**
 * Where an item is in the flow. `SENDING`: the AI and the reply check are running, a few seconds at most; no
 * teacher action fits then. `REPLY_BLOCKED`: the AI answered, the reply check stopped it, and the teacher sees it.
 */
enum class ItemStatus { SENDING, WAITING_FOR_TEACHER, SENT, BLOCKED, REPLY_BLOCKED }

/**
 * A sent item's AI result is a prototype until the class's teacher publishes it (D41). `REQUESTED`: the student asked
 * to publish, and it waits for the teacher.
 */
enum class PublishState { PROTOTYPE, REQUESTED, PUBLISHED }

/**
 * A student's prompt and what happened to it. The text fields are student data: never log them (non-negotiable 5).
 * [studentMessage] is what the student sees now. The reply fields stay null until the AI answers (or fails).
 */
@Entity
@Table(name = "prompt_item")
class PromptItem(
	@Id
	val id: UUID,

	@Column(name = "student_id", nullable = false)
	val studentId: UUID,

	@Column(name = "class_id", nullable = false)
	val classId: UUID,

	/** A hash of the HTTP session id (see `PromptService.sessionKey`). */
	@Column(name = "session_id", nullable = false)
	val sessionId: String,

	@Column(name = "prompt_text", nullable = false)
	val promptText: String,

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	var status: ItemStatus,

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	val outcome: Outcome,

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	val severity: Severity,

	@Column(nullable = false)
	val urgent: Boolean,

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	val category: Category,

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	val layer: Layer,

	@Column(name = "teacher_reason", nullable = false)
	val teacherReason: String,

	@Column(name = "student_message")
	var studentMessage: String?,

	/** Comma-separated tag names. */
	@Column(nullable = false)
	val tags: String,

	@Column(name = "created_at", nullable = false)
	val createdAt: Instant,

	@Column(name = "updated_at", nullable = false)
	var updatedAt: Instant,
) {
	@Column(name = "reply_text")
	var replyText: String? = null

	@Enumerated(EnumType.STRING)
	@Column(name = "reply_outcome")
	var replyOutcome: Outcome? = null

	@Enumerated(EnumType.STRING)
	@Column(name = "reply_category")
	var replyCategory: Category? = null

	@Enumerated(EnumType.STRING)
	@Column(name = "reply_layer")
	var replyLayer: Layer? = null

	@Column(name = "reply_reason")
	var replyReason: String? = null

	/** The reply check found something urgent (for example self-harm): the teacher sees the item first. */
	@Column(name = "reply_urgent", nullable = false)
	var replyUrgent: Boolean = false

	@Enumerated(EnumType.STRING)
	@Column(name = "reply_severity")
	var replySeverity: Severity? = null

	@Enumerated(EnumType.STRING)
	@Column(name = "publish_state", nullable = false)
	var publishState: PublishState = PublishState.PROTOTYPE

	/** When the teacher published it; null before. */
	@Column(name = "published_at")
	var publishedAt: Instant? = null

	/** Urgent for the teacher: the prompt or the reply. */
	val anyUrgent: Boolean get() = urgent || replyUrgent

	/** A severe block on the prompt or on the reply: the teacher sees it highlighted. */
	val severeBlock: Boolean get() = severity == Severity.SEVERE || replySeverity == Severity.SEVERE

	fun tagList(): List<String> = tags.split(',').filter { it.isNotBlank() }
}

interface PromptItemRepository : JpaRepository<PromptItem, UUID> {
	fun findAllByClassId(classId: UUID): List<PromptItem>

	fun findAllByStudentIdOrderByCreatedAtDesc(studentId: UUID): List<PromptItem>

	/**
	 * Moves the item to [to] only if its status is one of [from], so two teacher actions cannot both win.
	 * Returns the number of rows changed: 0 or 1.
	 */
	@Transactional
	@Modifying
	@Query(
		"update PromptItem i set i.status = :to, i.studentMessage = :message, i.updatedAt = :now " +
			"where i.id = :id and i.status in :from",
	)
	fun transition(
		@Param("id") id: UUID,
		@Param("from") from: Collection<ItemStatus>,
		@Param("to") to: ItemStatus,
		@Param("message") message: String?,
		@Param("now") now: Instant,
	): Int

	/**
	 * Moves a sent item's publish state from [from] to [to] only if it still fits, so two clicks cannot both win (D41).
	 * [publishedAt] is set on publish and stays null otherwise. Returns the number of rows changed: 0 or 1.
	 */
	@Transactional
	@Modifying
	@Query(
		"update PromptItem i set i.publishState = :to, i.publishedAt = :publishedAt, i.updatedAt = :now " +
			"where i.id = :id and i.status = com.classroomgate.items.ItemStatus.SENT and i.publishState = :from",
	)
	fun publishTransition(
		@Param("id") id: UUID,
		@Param("from") from: PublishState,
		@Param("to") to: PublishState,
		@Param("publishedAt") publishedAt: Instant?,
		@Param("now") now: Instant,
	): Int
}
