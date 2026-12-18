package io.github.beyondwin.fixthis.mcp.session

import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.dto.SessionStatusDto
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FeedbackSessionStoreReplaceSessionTest {
    @Test
    fun replacingTheCurrentSessionWithAClosedOneClearsTheCurrentSession() {
        val store = FeedbackSessionStore(clock = { 1_000L })
        val session = session("session-1")

        store.replaceSessionForDomain(session)
        store.openExistingSession(session.sessionId)
        store.replaceSessionForDomain(session.copy(status = SessionStatusDto.CLOSED))

        assertNull(store.currentSession())
    }

    @Test
    fun replacingAnotherSessionKeepsTheCurrentSession() {
        val store = FeedbackSessionStore(clock = { 1_000L })
        val current = store.openSession(packageName = "io.github.beyondwin.fixthis.sample", projectRoot = "/repo")

        store.replaceSessionForDomain(session("background-session"))

        assertEquals(current.sessionId, store.currentSession()?.sessionId)
    }

    private fun session(sessionId: String) = SessionDto(
        sessionId = sessionId,
        packageName = "io.github.beyondwin.fixthis.sample",
        projectRoot = "/repo",
        createdAtEpochMillis = 10L,
        updatedAtEpochMillis = 20L,
    )
}
