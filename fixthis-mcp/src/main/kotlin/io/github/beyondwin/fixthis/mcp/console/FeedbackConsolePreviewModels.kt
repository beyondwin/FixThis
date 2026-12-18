package io.github.beyondwin.fixthis.mcp.console

import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDraftDto
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotDto
import io.github.beyondwin.fixthis.mcp.session.runtime.RuntimeEvidenceCaptureResult
import kotlinx.serialization.Serializable

@Serializable
data class SaveSnapshotRequest(
    val sessionId: String? = null,
    val previewId: String,
    val workspaceId: String? = null,
    val items: List<AnnotationDraftDto>,
    val screen: SnapshotDto? = null,
    val frozenFingerprint: String? = null,
    val forceMismatchOverride: Boolean = false,
)

@Serializable
data class AgentHandoffRequest(
    val sessionId: String? = null,
    val itemIds: List<String> = emptyList(),
)

@Serializable
data class AgentHandoffResponse(
    val session: SessionDto,
    val prompt: String,
    val runtimeEvidence: RuntimeEvidenceCaptureResult? = null,
)
