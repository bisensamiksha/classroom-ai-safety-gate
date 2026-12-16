package com.classroomgate.items

import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/** The item writes that must happen together. Each transaction is short: none is open during an AI call. */
@Component
class ItemStore(
	private val items: PromptItemRepository,
	private val remarks: ItemRemarkRepository,
	private val actions: TeacherActionRepository,
) {
	fun save(item: PromptItem): PromptItem = items.save(item)

	/**
	 * A teacher allows or blocks an item: the status moves from one of [from] to [to] (with the new student
	 * message), and the action and the optional remark are recorded. False when the status did not fit.
	 */
	@Transactional
	fun teacherMove(
		itemId: UUID,
		teacherId: UUID,
		action: ActionType,
		from: Set<ItemStatus>,
		to: ItemStatus,
		studentMessage: String?,
		remark: String?,
	): Boolean {
		val now = now()
		if (items.transition(itemId, from, to, studentMessage, now) == 0) return false
		actions.save(TeacherAction(UUID.randomUUID(), itemId, teacherId, action, now))
		remark?.let { addRemark(itemId, teacherId, it, now) }
		return true
	}

	/** The student asks to publish a sent prototype (D41). False when the item is not sent or not a prototype. */
	@Transactional
	fun requestPublish(itemId: UUID): Boolean =
		items.publishTransition(itemId, PublishState.PROTOTYPE, PublishState.REQUESTED, null, now()) == 1

	/**
	 * The teacher publishes a requested item or keeps it a prototype (D41): the state moves from `REQUESTED` to [to]
	 * (with the publish time on `PUBLISHED`), and the action and the optional remark are recorded. False when the item
	 * is not sent or not requested.
	 */
	@Transactional
	fun teacherPublishMove(itemId: UUID, teacherId: UUID, action: ActionType, to: PublishState, remark: String?): Boolean {
		val now = now()
		val publishedAt = if (to == PublishState.PUBLISHED) now else null
		if (items.publishTransition(itemId, PublishState.REQUESTED, to, publishedAt, now) == 0) return false
		actions.save(TeacherAction(UUID.randomUUID(), itemId, teacherId, action, now))
		remark?.let { addRemark(itemId, teacherId, it, now) }
		return true
	}

	@Transactional
	fun addRemark(itemId: UUID, teacherId: UUID, remark: String) = addRemark(itemId, teacherId, remark, now())

	private fun addRemark(itemId: UUID, teacherId: UUID, remark: String, now: Instant) {
		remarks.save(ItemRemark(UUID.randomUUID(), itemId, teacherId, remark, now))
		actions.save(TeacherAction(UUID.randomUUID(), itemId, teacherId, ActionType.REMARK, now))
	}

	companion object {
		/** Microseconds, the precision Postgres keeps, so a saved time reads back the same. */
		fun now(): Instant = Instant.now().truncatedTo(ChronoUnit.MICROS)
	}
}
