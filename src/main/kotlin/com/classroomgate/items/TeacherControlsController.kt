package com.classroomgate.items

import com.classroomgate.auth.Access
import com.classroomgate.auth.CurrentUser
import com.classroomgate.gate.SafetyLevel
import com.classroomgate.people.SchoolClassRepository
import com.classroomgate.people.StudentRepository
import com.classroomgate.web.InvalidFieldsException
import org.slf4j.LoggerFactory
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/** Checked by hand after the access check, so a rejected value never reaches the log. */
data class AiOffRequest(val reason: String? = null)

data class StudentControlView(val studentId: UUID, val aiPaused: Boolean)

/** Read as a plain string and checked by hand, so an unknown value is never echoed or logged. */
data class SafetyLevelRequest(val level: String? = null)

data class ClassControlView(val classId: UUID, val aiEnabled: Boolean, val aiOffReason: String?, val safetyLevel: SafetyLevel)

/**
 * Teacher controls: pause one student's AI, switch AI off for the class with a reason, choose the class's safety
 * level (D31). Owner of the class only (non-negotiable 4). Logs ids and actions, never the reason (non-negotiable 5).
 */
@RestController
@RequestMapping("/api")
class TeacherControlsController(
	private val access: Access,
	private val students: StudentRepository,
	private val classes: SchoolClassRepository,
	private val actions: TeacherActionRepository,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	@PostMapping("/students/{studentId}/pause")
	@Transactional
	fun pause(user: CurrentUser, @PathVariable studentId: UUID): StudentControlView = setPaused(user, studentId, true)

	@PostMapping("/students/{studentId}/unpause")
	@Transactional
	fun unpause(user: CurrentUser, @PathVariable studentId: UUID): StudentControlView = setPaused(user, studentId, false)

	@PostMapping("/classes/{classId}/ai-off")
	@Transactional
	fun aiOff(user: CurrentUser, @PathVariable classId: UUID, @RequestBody(required = false) body: AiOffRequest?): ClassControlView {
		val schoolClass = access.requireTeacherOwns(user, classId)
		val reason = body?.reason?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_REASON }
			?: throw InvalidFieldsException(listOf("reason"))
		schoolClass.aiEnabled = false
		schoolClass.aiOffReason = reason
		classes.save(schoolClass)
		record(user, ActionType.AI_OFF, null, classId)
		return ClassControlView(classId, false, reason, schoolClass.safetyLevel)
	}

	@PostMapping("/classes/{classId}/ai-on")
	@Transactional
	fun aiOn(user: CurrentUser, @PathVariable classId: UUID): ClassControlView {
		val schoolClass = access.requireTeacherOwns(user, classId)
		schoolClass.aiEnabled = true
		schoolClass.aiOffReason = null
		classes.save(schoolClass)
		record(user, ActionType.AI_ON, null, classId)
		return ClassControlView(classId, true, null, schoolClass.safetyLevel)
	}

	/** Standard or Stricter (D31). A missing or unknown level is 400 with the field name only. */
	@PostMapping("/classes/{classId}/safety-level")
	@Transactional
	fun safetyLevel(
		user: CurrentUser,
		@PathVariable classId: UUID,
		@RequestBody(required = false) body: SafetyLevelRequest?,
	): ClassControlView {
		val schoolClass = access.requireTeacherOwns(user, classId)
		val level = SafetyLevel.entries.firstOrNull { it.name == body?.level } ?: throw InvalidFieldsException(listOf("level"))
		schoolClass.safetyLevel = level
		classes.save(schoolClass)
		record(user, ActionType.SAFETY_LEVEL, null, classId)
		log.info("safety level set teacherId={} classId={} level={}", user.id, classId, level)
		return ClassControlView(classId, schoolClass.aiEnabled, schoolClass.aiOffReason, level)
	}

	/** 403 for a student; 404 when the student does not exist or is not in the teacher's class. */
	private fun setPaused(user: CurrentUser, studentId: UUID, paused: Boolean): StudentControlView {
		access.requireTeacher(user)
		val student = students.findByIdOrNull(studentId) ?: run {
			log.info("access denied userId={} studentId={} outcome=no_student", user.id, studentId)
			throw ResponseStatusException(HttpStatus.NOT_FOUND)
		}
		access.requireTeacherOwns(user, student.classId)
		student.aiPaused = paused
		students.save(student)
		record(user, if (paused) ActionType.PAUSE else ActionType.UNPAUSE, student.id, student.classId)
		return StudentControlView(student.id, paused)
	}

	private fun record(user: CurrentUser, action: ActionType, studentId: UUID?, classId: UUID) {
		actions.save(TeacherAction(UUID.randomUUID(), null, user.id, action, ItemStore.now(), studentId, classId))
		log.info("teacher control teacherId={} action={} classId={} studentId={}", user.id, action, classId, studentId)
	}

	private companion object {
		const val MAX_REASON = 500
	}
}
