package com.classroomgate.auth

import com.classroomgate.gate.Policy
import com.classroomgate.gate.SafetyLevel
import com.classroomgate.people.SchoolClassRepository
import com.classroomgate.people.Student
import com.classroomgate.people.StudentRepository
import com.classroomgate.people.Teacher
import com.classroomgate.people.TeacherRepository
import com.fasterxml.jackson.annotation.JsonInclude
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import jakarta.validation.constraints.NotNull
import org.slf4j.LoggerFactory
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/** A seed user on the login page. */
data class LoginUser(val id: UUID, val username: String, val role: Role, val label: String)

data class LoginRequest(@field:NotNull val userId: UUID?)

data class ClassInfo(val id: UUID, val name: String, val aiEnabled: Boolean, val aiOffReason: String?, val safetyLevel: SafetyLevel)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class Me(
	val id: UUID,
	val username: String,
	val role: Role,
	val label: String,
	/** Set for a student. */
	val classId: UUID? = null,
	/** Set for a teacher. */
	val classIds: List<UUID>? = null,
	/** Set for a teacher: the same classes as [classIds], with names for the page header. */
	val classes: List<ClassInfo>? = null,
	/** Set for a student: the teacher has paused this student's AI. */
	val aiPaused: Boolean? = null,
	/** Set for a student: false when the teacher has switched off AI for the class. */
	val classAiEnabled: Boolean? = null,
	/** Set for a student while AI is stopped for them: the text the page shows. Null while AI is on. */
	val aiMessage: String? = null,
)

/** Fake login (D6): pick a seed user. The server still checks access on every call. */
@RestController
@RequestMapping("/api")
class SessionController(
	private val teachers: TeacherRepository,
	private val students: StudentRepository,
	private val classes: SchoolClassRepository,
	private val gatePolicy: Policy,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	@GetMapping("/users")
	fun users(): List<LoginUser> =
		teachers.findAllByOrderByUsername().map { LoginUser(it.id, it.username, Role.TEACHER, it.label()) } +
			students.findAllByOrderByUsername().map { LoginUser(it.id, it.username, Role.STUDENT, it.label()) }

	@PostMapping("/session")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	fun login(@Valid @RequestBody body: LoginRequest, request: HttpServletRequest) {
		val userId = requireNotNull(body.userId)
		val role = when {
			teachers.existsById(userId) -> Role.TEACHER
			students.existsById(userId) -> Role.STUDENT
			else -> {
				log.info("login rejected outcome=unknown_user")
				throw ResponseStatusException(HttpStatus.NOT_FOUND)
			}
		}
		// A fresh session on login, so an old session id cannot be reused.
		request.getSession(false)?.invalidate()
		SessionUser.store(request.getSession(true), CurrentUser(userId, role))
		log.info("login userId={} role={}", userId, role)
	}

	@DeleteMapping("/session")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	fun logout(request: HttpServletRequest) {
		val session = request.getSession(false) ?: return
		SessionUser.read(session)?.let { log.info("logout userId={}", it.id) }
		session.invalidate()
	}

	@GetMapping("/me")
	fun me(user: CurrentUser): Me = when (user.role) {
		Role.TEACHER -> {
			val teacher = teachers.findByIdOrNull(user.id) ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED)
			val owned = classes.findAllByTeacherIdOrderByName(teacher.id)
			Me(
				teacher.id, teacher.username, Role.TEACHER, teacher.label(),
				classIds = owned.map { it.id },
				classes = owned.map { ClassInfo(it.id, it.name, it.aiEnabled, it.aiOffReason, it.safetyLevel) },
			)
		}
		Role.STUDENT -> {
			val student = students.findByIdOrNull(user.id) ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED)
			val studentClass = classes.findByIdOrNull(student.classId)
			val classAiEnabled = studentClass?.aiEnabled ?: true
			Me(
				student.id, student.username, Role.STUDENT, student.label(), classId = student.classId,
				aiPaused = student.aiPaused, classAiEnabled = classAiEnabled,
				aiMessage = aiMessage(classAiEnabled, student.aiPaused),
			)
		}
	}

	/** The same order as the prompt flow (`PromptService.submit`): the class switch wins over a pause. */
	private fun aiMessage(classAiEnabled: Boolean, paused: Boolean): String? = when {
		!classAiEnabled -> gatePolicy.messages.classOff()
		paused -> gatePolicy.messages.paused()
		else -> null
	}

	private fun Teacher.label() = displayName

	private fun Student.label() = nickname ?: username
}
