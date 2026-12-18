package io.github.beyondwin.fixthis.mcp.session

import io.github.beyondwin.fixthis.compose.core.model.FixThisRect
import io.github.beyondwin.fixthis.compose.core.source.SourceIndex
import io.github.beyondwin.fixthis.compose.core.source.SourceIndexEntry
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDraftDto
import io.github.beyondwin.fixthis.mcp.session.dto.FeedbackTargetType
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionStore
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class SourceInstallChangeTest {
    @Test
    fun freshDraftAndRestoredPreviewUseCurrentInstallationWithoutRewritingHistory() = runBlocking {
        val root = Files.createTempDirectory("install-change").toFile()
        val bridge = FakeFixThisBridge()
        val service = FeedbackSessionService(bridge, FeedbackSessionStore(), root.absolutePath, "io.github.beyondwin.fixthis.sample")
        val id = service.openSession(null, newSession = true).sessionId
        val draft = AnnotationDraftDto(
            targetType = FeedbackTargetType.NODE,
            nodeUid = "email-label",
            bounds = FixThisRect(28f, 77f, 692f, 186f),
            comment = "Rename",
        )
        fun install(epoch: Long?, file: String) {
            bridge.installEpochMillis = epoch
            bridge.sourceIndex = SourceIndex(entries = listOf(SourceIndexEntry(file, line = 1, testTags = listOf("emailField"))))
        }
        try {
            install(1L, "Before.kt")
            val before = service.capturePreview(id)
            val frozen = service.capturePreview(id)
            service.savePreviewFeedbackItems(id, before.previewId, listOf(draft))
            assertEquals(1, bridge.readSourceIndexCount)
            install(2L, "After.kt")
            val after = service.capturePreview(id)
            service.savePreviewFeedbackItems(id, after.previewId, listOf(draft))
            service.savePreviewFeedbackItems(id, frozen.previewId, listOf(draft))
            assertEquals(2, bridge.readSourceIndexCount)
            install(null, "Unknown.kt")
            service.savePreviewFeedbackItems(id, "expired", listOf(draft), fallbackScreen = before.screen)
            bridge.statusError = IOException("unavailable")
            install(null, "Uncached.kt")
            val result = service.savePreviewFeedbackItems(id, "restored", listOf(draft), fallbackScreen = after.screen)
            assertEquals(
                listOf("Before.kt", "After.kt", "After.kt", "Unknown.kt", "Uncached.kt"),
                result.items.map { it.sourceCandidates.single().file },
            )
        } finally {
            root.deleteRecursively()
        }
        Unit
    }
}
