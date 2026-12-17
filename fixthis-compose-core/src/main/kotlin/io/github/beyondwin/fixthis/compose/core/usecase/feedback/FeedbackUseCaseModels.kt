@file:Suppress("DEPRECATION")

package io.github.beyondwin.fixthis.compose.core.usecase.feedback

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS
import io.github.beyondwin.fixthis.compose.core.domain.annotation.Annotation
import io.github.beyondwin.fixthis.compose.core.domain.common.AnnotationId
import io.github.beyondwin.fixthis.compose.core.domain.common.SessionId
import io.github.beyondwin.fixthis.compose.core.domain.common.SnapshotId
import io.github.beyondwin.fixthis.compose.core.domain.snapshot.Snapshot

@Deprecated(UNUSED_BY_FIXTHIS)
data class SaveCapturedSnapshotCommand(
    val sessionId: SessionId,
    val snapshot: Snapshot,
)

@Deprecated(UNUSED_BY_FIXTHIS)
data class CreateFeedbackAnnotationCommand(
    val sessionId: SessionId,
    val snapshotId: SnapshotId,
    val draft: Annotation,
)

@Deprecated(UNUSED_BY_FIXTHIS)
data class SavePreviewFeedbackCommand(
    val sessionId: SessionId,
    val snapshot: Snapshot,
    val drafts: List<Annotation>,
    val allowBlankComments: Boolean = false,
)

@Deprecated(UNUSED_BY_FIXTHIS)
data class CreateHandoffBatchCommand(
    val sessionId: SessionId,
    val annotationIds: List<AnnotationId>,
    val markdownSnapshot: String?,
)
