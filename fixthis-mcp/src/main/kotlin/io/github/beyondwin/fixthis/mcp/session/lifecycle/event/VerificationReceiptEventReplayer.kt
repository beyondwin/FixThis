package io.github.beyondwin.fixthis.mcp.session.lifecycle.event

import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.lifecycle.event.eventlog.SessionEvent
import io.github.beyondwin.fixthis.mcp.session.lifecycle.event.eventlog.eventLogJson
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationReceiptDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromJsonElement

internal object VerificationReceiptEventReplayer {
    fun apply(session: SessionDto, event: SessionEvent): SessionDto {
        require(event.type == "feedbackVerified") {
            "Unsupported verification-receipt event type: ${event.type}"
        }
        val payload = eventLogJson.decodeFromJsonElement(
            FeedbackVerifiedPayload.serializer(),
            event.payload,
        )
        return SessionReducer.reduce(
            session,
            SessionMutation.AttachVerificationReceipt(payload.receipt, event.epochMillis),
        )
    }
}

@Serializable
private data class FeedbackVerifiedPayload(
    val receipt: FeedbackVerificationReceiptDto,
)
