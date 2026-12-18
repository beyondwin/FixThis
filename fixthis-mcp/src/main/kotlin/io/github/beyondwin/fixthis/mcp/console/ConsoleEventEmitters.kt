package io.github.beyondwin.fixthis.mcp.console

import io.github.beyondwin.fixthis.cli.fixThisJson
import io.github.beyondwin.fixthis.mcp.console.events.ConsoleEventBus
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionSummary
import io.github.beyondwin.fixthis.mcp.session.preview.FeedbackPreviewSnapshot
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

internal fun ConsoleEventBus.emitSessionUpdated(session: SessionDto) {
    emit(
        "session-updated",
        buildJsonObject {
            put("sessionId", session.sessionId)
            put("session", fixThisJson.encodeToJsonElement(SessionDto.serializer(), session).jsonObject)
        },
    )
    emit(
        "sessions-updated",
        buildJsonObject {
            put("sessionId", session.sessionId)
            put(
                "summary",
                fixThisJson.encodeToJsonElement(
                    FeedbackSessionSummary.serializer(),
                    FeedbackSessionSummary.from(session),
                ).jsonObject,
            )
        },
    )
}

internal fun ConsoleEventBus.emitPreviewReady(
    sessionId: String,
    preview: FeedbackPreviewSnapshot,
) {
    emit(
        "preview-ready",
        buildJsonObject {
            put("sessionId", sessionId)
            put(
                "preview",
                fixThisJson.encodeToJsonElement(
                    FeedbackPreviewSnapshot.serializer(),
                    preview,
                ).jsonObject,
            )
        },
    )
}
