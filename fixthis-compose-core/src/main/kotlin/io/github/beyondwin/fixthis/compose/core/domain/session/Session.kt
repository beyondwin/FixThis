@file:Suppress("DEPRECATION")

package io.github.beyondwin.fixthis.compose.core.domain.session

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS
import io.github.beyondwin.fixthis.compose.core.domain.annotation.Annotation
import io.github.beyondwin.fixthis.compose.core.domain.common.SessionId
import io.github.beyondwin.fixthis.compose.core.domain.snapshot.Snapshot

@Deprecated(UNUSED_BY_FIXTHIS)
data class Session(
    val id: SessionId,
    val packageName: String,
    val projectRoot: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val snapshots: List<Snapshot> = emptyList(),
    val annotations: List<Annotation> = emptyList(),
    val handoffBatches: List<SessionHandoffBatch> = emptyList(),
    val status: SessionStatus = SessionStatus.ACTIVE,
)

@Deprecated(UNUSED_BY_FIXTHIS)
data class SessionHandoffBatch(
    val id: String,
    val sequenceNumber: Int,
    val createdAtEpochMillis: Long,
    val annotationIds: List<String>,
    val markdownSnapshot: String? = null,
)

@Deprecated(UNUSED_BY_FIXTHIS)
enum class SessionStatus {
    ACTIVE,
    READY_FOR_AGENT,
    CLOSED,
}
