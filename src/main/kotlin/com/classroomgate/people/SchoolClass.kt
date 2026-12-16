package com.classroomgate.people

import com.classroomgate.gate.SafetyLevel
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

@Entity
@Table(name = "school_class")
class SchoolClass(
	@Id
	val id: UUID,

	@Column(nullable = false)
	val name: String,

	@Column(name = "school_name", nullable = false)
	val schoolName: String,

	@Column(name = "teacher_id", nullable = false)
	val teacherId: UUID,

	/** Set by the teacher: while false, every prompt in the class is blocked without the gate or the AI. */
	@Column(name = "ai_enabled", nullable = false)
	var aiEnabled: Boolean = true,

	/** Teacher-written text: never log it. Null while AI is on. */
	@Column(name = "ai_off_reason")
	var aiOffReason: String? = null,

	/** Set by the teacher (D31): Standard (the default) or Stricter. The gate checks prompts and replies with it. */
	@Enumerated(EnumType.STRING)
	@Column(name = "safety_level", nullable = false)
	var safetyLevel: SafetyLevel = SafetyLevel.STANDARD,
)

interface SchoolClassRepository : JpaRepository<SchoolClass, UUID> {
	fun findByIdAndTeacherId(id: UUID, teacherId: UUID): SchoolClass?

	fun findAllByTeacherIdOrderByName(teacherId: UUID): List<SchoolClass>
}
