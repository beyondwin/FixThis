package io.github.beyondwin.fixthis.mcp.session.preview

import io.github.beyondwin.fixthis.cli.readiness.FirstRunReadiness
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotDto
import kotlinx.serialization.Serializable

@Serializable
data class FeedbackPreviewSnapshot(
    val previewId: String,
    val screen: SnapshotDto,
    val previewAvailable: Boolean = true,
    val readiness: FirstRunReadiness? = null,
)
