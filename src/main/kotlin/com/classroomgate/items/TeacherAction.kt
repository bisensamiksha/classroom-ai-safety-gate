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

enum class ActionType { ALLOW, BLOCK, REMARK }

/** One teacher action on an item: who, what, when. */
@Entity
@Table(name = "teacher_action")
class TeacherAction(
	@Id
	val id: UUID,

	@Column(name = "item_id", nullable = false)
	val itemId: UUID,

	@Column(name = "teacher_id", nullable = false)
	val teacherId: UUID,

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	val action: ActionType,

	@Column(name = "created_at", nullable = false)
	val createdAt: Instant,
)

interface TeacherActionRepository : JpaRepository<TeacherAction, UUID>
