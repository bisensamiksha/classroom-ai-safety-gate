package com.classroomgate.people

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

@Entity
@Table(name = "teacher")
class Teacher(
	@Id
	val id: UUID,

	@Column(nullable = false, unique = true)
	val username: String,

	@Column(name = "display_name", nullable = false)
	val displayName: String,
)

interface TeacherRepository : JpaRepository<Teacher, UUID> {
	fun findAllByOrderByUsername(): List<Teacher>
}
