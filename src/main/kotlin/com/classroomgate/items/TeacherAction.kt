package com.classroomgate.items

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import java.time.Instant
import java.util.UUID

enum class ActionType { ALLOW, BLOCK, REMARK, PAUSE, UNPAUSE, AI_OFF, AI_ON, SAFETY_LEVEL, PUBLISH, KEEP_PROTOTYPE }

/** One teacher action on an item: who, what, when. */
@Entity
@Table(name = "teacher_action")
class TeacherAction(
	@Id
	val id: UUID,

	/** Null for the student and class controls (`PAUSE`, `UNPAUSE`, `AI_OFF`, `AI_ON`, `SAFETY_LEVEL`). */
	@Column(name = "item_id")
	val itemId: UUID?,

	@Column(name = "teacher_id", nullable = false)
	val teacherId: UUID,

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	val action: ActionType,

	@Column(name = "created_at", nullable = false)
	val createdAt: Instant,

	@Column(name = "student_id")
	val studentId: UUID? = null,

	@Column(name = "class_id")
	val classId: UUID? = null,
)

interface TeacherActionRepository : JpaRepository<TeacherAction, UUID>
