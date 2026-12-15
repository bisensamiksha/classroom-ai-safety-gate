package com.classroomgate.people

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

/**
 * Non-negotiable 1: a pseudonymous username in a class, nothing more.
 * Never add email, birth date, phone, address or real-name fields (StudentPrivacyTest checks this).
 */
@Entity
@Table(name = "student")
class Student(
	@Id
	val id: UUID,

	@Column(nullable = false, unique = true)
	val username: String,

	/** Optional, set by the teacher. */
	@Column
	val nickname: String?,

	@Column(name = "class_id", nullable = false)
	val classId: UUID,

	/** Set by the teacher: this student's prompts are blocked without the gate or the AI. */
	@Column(name = "ai_paused", nullable = false)
	var aiPaused: Boolean = false,
)

interface StudentRepository : JpaRepository<Student, UUID> {
	fun findAllByOrderByUsername(): List<Student>

	fun findAllByClassIdOrderByUsername(classId: UUID): List<Student>
}
