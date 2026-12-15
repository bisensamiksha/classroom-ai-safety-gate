package com.classroomgate.items

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import java.time.Instant
import java.util.UUID

/** A teacher's remark on an item. The student sees it on their own item. The text is never logged. */
@Entity
@Table(name = "item_remark")
class ItemRemark(
	@Id
	val id: UUID,

	@Column(name = "item_id", nullable = false)
	val itemId: UUID,

	@Column(name = "teacher_id", nullable = false)
	val teacherId: UUID,

	@Column(nullable = false)
	val remark: String,

	@Column(name = "created_at", nullable = false)
	val createdAt: Instant,
)

interface ItemRemarkRepository : JpaRepository<ItemRemark, UUID> {
	fun findAllByItemIdInOrderByCreatedAt(itemIds: Collection<UUID>): List<ItemRemark>
}
