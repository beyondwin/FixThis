package io.github.beyondwin.fixthis.mcp.session.lifecycle.event

import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationStatusDto
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.dto.SessionStatusDto
import io.github.beyondwin.fixthis.mcp.session.handoff.FeedbackDelivery
import io.github.beyondwin.fixthis.mcp.session.handoff.FeedbackHandoffBatch
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.canHandOff
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.selectionChanged

internal data class PreparedHandoffMutation(
    val session: SessionDto,
    val batch: FeedbackHandoffBatch,
)

internal object FeedbackSessionHandoffMutation {
    fun prepare(
        session: SessionDto,
        targetItemIds: List<String>?,
        markdownSnapshot: String?,
        now: Long,
        batchId: () -> String,
    ): PreparedHandoffMutation? {
        val targetSet = targetItemIds?.toSet()
        val candidates = session.items.filter { item ->
            (targetSet == null || item.itemId in targetSet) && item.canHandOff()
        }
        if (candidates.isEmpty()) return null

        val selected = candidates.map { it.itemId }
        if (targetSet != null && targetSet != selected.toSet()) {
            selectionChanged()
        }
        val batch = FeedbackHandoffBatch(
            batchId = batchId(),
            sequenceNumber = session.handoffBatches.size + 1,
            createdAtEpochMillis = now,
            itemIds = targetItemIds?.distinct() ?: selected,
            markdownSnapshot = markdownSnapshot,
        )
        val selectedIds = selected.toSet()
        val updatedItems = session.items.map { item ->
            when {
                item.itemId !in selectedIds -> item

                item.delivery == FeedbackDelivery.DRAFT -> item.copy(
                    delivery = FeedbackDelivery.SENT,
                    handoffBatchId = batch.batchId,
                    sentAtEpochMillis = now,
                    lastHandedOffAtEpochMillis = now,
                    status = AnnotationStatusDto.READY,
                    updatedAtEpochMillis = now,
                )

                else -> item.copy(
                    handoffBatchId = batch.batchId,
                    lastHandedOffAtEpochMillis = now,
                    updatedAtEpochMillis = now,
                )
            }
        }
        return PreparedHandoffMutation(
            session = session.copy(
                items = updatedItems,
                handoffBatches = session.handoffBatches + batch,
                status = SessionStatusDto.READY_FOR_AGENT,
                updatedAtEpochMillis = now,
            ),
            batch = batch,
        )
    }
}
