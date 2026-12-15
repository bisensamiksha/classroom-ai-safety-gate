package com.classroomgate.auth

import com.classroomgate.people.SchoolClass
import com.classroomgate.people.SchoolClassRepository
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/**
 * The access rules, in one place (non-negotiable 4). Every endpoint that reads class or student data calls one of these.
 * A student on a teacher endpoint gets 403; a teacher asking for a class they do not own gets 404, so the class's
 * existence is not revealed.
 */
@Component
class Access(private val classes: SchoolClassRepository) {

	private val log = LoggerFactory.getLogger(javaClass)

	fun requireTeacher(user: CurrentUser) {
		if (user.role != Role.TEACHER) {
			log.info("access denied userId={} outcome=not_a_teacher", user.id)
			throw ResponseStatusException(HttpStatus.FORBIDDEN)
		}
	}

	fun requireTeacherOwns(user: CurrentUser, classId: UUID): SchoolClass {
		requireTeacher(user)
		return classes.findByIdAndTeacherId(classId, user.id) ?: run {
			log.info("access denied userId={} classId={} outcome=not_owner", user.id, classId)
			throw ResponseStatusException(HttpStatus.NOT_FOUND)
		}
	}

	fun requireStudent(user: CurrentUser) {
		if (user.role != Role.STUDENT) {
			log.info("access denied userId={} outcome=not_a_student", user.id)
			throw ResponseStatusException(HttpStatus.FORBIDDEN)
		}
	}
}
