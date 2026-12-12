package io.github.beyondwin.fixthis.mcp.console

import com.sun.net.httpserver.HttpExchange
import io.github.beyondwin.fixthis.mcp.session.FeedbackSessionService
import io.github.beyondwin.fixthis.mcp.session.handoff.CompactHandoffRenderer
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.requireSelection

internal class HandoffPreviewRoutes(private val service: FeedbackSessionService) : ConsoleRoute {
    private val pathPrefix = "/api/sessions/"
    private val pathSuffix = "/handoff-preview"

    override fun matches(path: String): Boolean = path.startsWith(pathPrefix) &&
        path.endsWith(pathSuffix) &&
        path.length > pathPrefix.length + pathSuffix.length

    override fun handle(exchange: HttpExchange) {
        val raw = exchange.requestURI.path
        if (!matches(raw)) return
        val sessionId = raw.removePrefix(pathPrefix).removeSuffix(pathSuffix)
        if (sessionId.isBlank()) throw FeedbackConsoleHttpException(404, "session not found")

        exchange.requireMethod("POST") {
            val body = exchange.decodeJsonBody(HandoffPreviewRequest.serializer(), blankValue = HandoffPreviewRequest())
            if (body.itemIds.isEmpty()) {
                throw FeedbackConsoleHttpException(400, "itemIds must not be empty")
            }
            val session = service.findSession(sessionId)
                ?: throw FeedbackConsoleHttpException(404, "session not found")
            session.requireSelection(body.itemIds)
            val markdown = CompactHandoffRenderer.render(session, itemIds = body.itemIds)
            exchange.sendMarkdown(200, markdown)
        }
    }
}
