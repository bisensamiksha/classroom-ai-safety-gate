package com.classroomgate.people

import com.classroomgate.auth.Access
import com.classroomgate.auth.CurrentUser
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class ClassStudent(val id: UUID, val username: String, val nickname: String?, val aiPaused: Boolean)

/** Teacher endpoint: the students of one class. Owner only (Access.requireTeacherOwns). */
@RestController
class ClassStudentsController(
	private val access: Access,
	private val students: StudentRepository,
) {
	@GetMapping("/api/classes/{classId}/students")
	fun students(user: CurrentUser, @PathVariable classId: UUID): List<ClassStudent> {
		access.requireTeacherOwns(user, classId)
		return students.findAllByClassIdOrderByUsername(classId).map { ClassStudent(it.id, it.username, it.nickname, it.aiPaused) }
	}
}
