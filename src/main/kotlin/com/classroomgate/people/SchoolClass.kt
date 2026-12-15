package com.classroomgate.people

import jakarta.persistence.Column
import jakarta.persistence.Entity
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
)

interface SchoolClassRepository : JpaRepository<SchoolClass, UUID> {
	fun findByIdAndTeacherId(id: UUID, teacherId: UUID): SchoolClass?

	fun findAllByTeacherIdOrderByName(teacherId: UUID): List<SchoolClass>
}
