package com.classroomgate.items

import com.classroomgate.auth.Access
import com.classroomgate.auth.CurrentUser
import com.classroomgate.web.InvalidFieldsException
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

/** Checked by hand after the identity check, not with `@Valid` (a rejected value must never reach the log). */
data class PromptRequest(val text: String? = null)

data class RemarkRequest(val remark: String? = null)

/** Student endpoints: send a prompt, read your own items, ask to publish one. */
@RestController
@RequestMapping("/api")
class StudentItemsController(
	private val access: Access,
	private val prompts: PromptService,
	private val reader: ItemReader,
) {
	@PostMapping("/prompts")
	@ResponseStatus(HttpStatus.CREATED)
	fun send(user: CurrentUser, @RequestBody(required = false) body: PromptRequest?, request: HttpServletRequest): StudentItemView {
		access.requireStudent(user)
		val text = body?.text?.takeIf { it.isNotBlank() } ?: throw InvalidFieldsException(listOf("text"))
		return reader.studentItem(prompts.submit(user.id, request.getSession(false).id, text))
	}

	@GetMapping("/my/items")
	fun myItems(user: CurrentUser): List<StudentItemView> {
		access.requireStudent(user)
		return reader.studentItems(user.id)
	}

	/** Ask the teacher to publish a sent prototype (D41). Own items only: another student's item is 404. */
	@PostMapping("/my/items/{id}/publish-request")
	fun requestPublish(user: CurrentUser, @PathVariable id: UUID): StudentItemView =
		reader.studentItem(prompts.requestPublish(user, id))
}

/** Teacher endpoints: the class list and the actions on an item. Owner of the item's class only. */
@RestController
@RequestMapping("/api")
class TeacherItemsController(
	private val access: Access,
	private val prompts: PromptService,
	private val reader: ItemReader,
) {
	@GetMapping("/classes/{classId}/items")
	fun classItems(user: CurrentUser, @PathVariable classId: UUID): List<TeacherItemView> {
		access.requireTeacherOwns(user, classId)
		return reader.classItems(classId)
	}

	@PostMapping("/items/{id}/allow")
	fun allow(user: CurrentUser, @PathVariable id: UUID, @RequestBody(required = false) body: RemarkRequest?): TeacherItemView =
		reader.teacherItem(prompts.allow(user, id, body?.remark).id)

	@PostMapping("/items/{id}/block")
	fun block(user: CurrentUser, @PathVariable id: UUID, @RequestBody(required = false) body: RemarkRequest?): TeacherItemView =
		reader.teacherItem(prompts.block(user, id, body?.remark).id)

	@PostMapping("/items/{id}/publish")
	fun publish(user: CurrentUser, @PathVariable id: UUID): TeacherItemView =
		reader.teacherItem(prompts.publish(user, id).id)

	@PostMapping("/items/{id}/keep-prototype")
	fun keepPrototype(user: CurrentUser, @PathVariable id: UUID, @RequestBody(required = false) body: RemarkRequest?): TeacherItemView =
		reader.teacherItem(prompts.keepPrototype(user, id, body?.remark).id)

	@PostMapping("/items/{id}/remarks")
	fun addRemark(user: CurrentUser, @PathVariable id: UUID, @RequestBody(required = false) body: RemarkRequest?): TeacherItemView =
		reader.teacherItem(prompts.addRemark(user, id, body?.remark).id)
}
