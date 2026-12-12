package io.github.beyondwin.fixthis.mcp.console

import io.github.beyondwin.fixthis.compose.core.model.FixThisRect
import io.github.beyondwin.fixthis.mcp.fixtures.ConsoleHttpTestClient
import io.github.beyondwin.fixthis.mcp.fixtures.seedSessionWithOneItem
import io.github.beyondwin.fixthis.mcp.session.FeedbackSessionService
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDto
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationTargetDto
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotDto
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionException
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionStore
import io.github.beyondwin.fixthis.mcp.session.runtime.RuntimeEvidencePolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ConsoleConcurrentHandoffTest {
    @Test
    fun ordinarySendRejectsAnItemSentByAnotherTabDuringCollection() {
        val bridge = CountingRuntimeBridge()
        val store = FeedbackSessionStore()
        val service = FeedbackSessionService(bridge, store, "/repo", "io.github.beyondwin.fixthis.sample")
        val (sessionId, itemId) = seedSessionWithOneItem(store, service)
        service.updateRuntimeEvidencePolicy(sessionId, RuntimeEvidencePolicy.AUTO_ON_HANDOFF)
        var competingBatchCount = 0
        bridge.onContext = {
            service.sendDraftToAgent(sessionId, listOf(itemId))
            competingBatchCount = service.getSession(sessionId).handoffBatches.size
        }
        val server = FeedbackConsoleServer(service = service, port = 0)
        server.start()
        try {
            val client = ConsoleHttpTestClient(server.url)
            val body = """{"sessionId":"$sessionId","itemIds":["$itemId"]}"""
            val path = "/api/agent-handoffs"
            val response = client.postJson(path, body, mapOf("X-FixThis-Draft-Only" to "true"))
            assertEquals(1, bridge.runtimeCalls.get())
            assertEquals(1, competingBatchCount)
            assertEquals(409, response.statusCode)
            assertEquals(1, service.getSession(sessionId).handoffBatches.size)

            bridge.onContext = {}
            assertEquals(200, client.postJson(path, body).statusCode)
            assertEquals(2, service.getSession(sessionId).handoffBatches.size)
        } finally {
            server.stop()
        }
    }

    @Test
    fun draftOnlyCommitRejectsTheEntireOverlappingSelectionInsideTheMutation() {
        val store = FeedbackSessionStore()
        val sessionId = store.openSession("io.github.beyondwin.fixthis.sample", "/repo").sessionId
        val screen = SnapshotDto("pending", 0L, displayName = "Checkout")
        val note = AnnotationDto(
            itemId = "pending",
            screenId = screen.screenId,
            createdAtEpochMillis = 0L,
            updatedAtEpochMillis = 0L,
            target = AnnotationTargetDto.Area(FixThisRect(0f, 0f, 10f, 10f)),
            comment = "First",
        )
        val saved = store.addScreenWithItems(sessionId, screen, listOf(note, note.copy(comment = "Second")))
        val ids = saved.items.map { it.itemId }
        val first = store.sendDraftToAgent(sessionId, "one", ids.take(1), draftOnly = true)

        val error = assertFailsWith<FeedbackSessionException> {
            store.sendDraftToAgent(sessionId, "both", ids, draftOnly = true)
        }
        assertTrue(error.message.orEmpty().contains("ITEM_NOT_EDITABLE"))
        assertEquals(first, store.getSession(sessionId))
        assertEquals(2, store.sendDraftToAgent(sessionId, "explicit", ids).handoffBatches.size)
    }
}
