package io.github.beyondwin.fixthis.mcp.session.dto

import io.github.beyondwin.fixthis.compose.core.model.FixThisRect
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class FeedbackTargetType {
    @SerialName("area")
    AREA,

    @SerialName("node")
    NODE,
}

@Serializable
data class AnnotationDraftDto(
    val draftItemId: String? = null,
    val targetType: FeedbackTargetType,
    val bounds: FixThisRect,
    val nodeUid: String? = null,
    val label: String? = null,
    val severity: AnnotationSeverityDto = AnnotationSeverityDto.MED,
    val status: AnnotationStatusDto = AnnotationStatusDto.OPEN,
    val comment: String,
)
