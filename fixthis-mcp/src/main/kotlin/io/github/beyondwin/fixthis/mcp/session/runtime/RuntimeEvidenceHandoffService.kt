package io.github.beyondwin.fixthis.mcp.session.runtime

import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionException
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.requireHandoffSelection
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.selectionChanged
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap

data class SendDraftToAgentWithRuntimeEvidenceResult(
    val session: SessionDto,
    val prompt: String,
    val runtimeEvidence: RuntimeEvidenceCaptureResult,
)

internal class RuntimeEvidenceHandoffService(
    private val readSession: (String) -> SessionDto,
    private val collect: suspend (RuntimeEvidenceCaptureRequest) -> RuntimeEvidenceCaptureResult,
    private val render: (SessionDto, List<String>) -> String,
    private val markSent: (String, String, List<String>, Boolean) -> SessionDto,
) {
    private val inFlight = ConcurrentHashMap<HandoffKey, CompletableDeferred<SendDraftToAgentWithRuntimeEvidenceResult>>()

    // Every owner failure must complete the shared deferred so concurrent waiters cannot hang.
    @Suppress("TooGenericExceptionCaught")
    suspend fun sendDraftToAgentWithRuntimeEvidence(
        sessionId: String,
        itemIds: List<String>,
        draftOnly: Boolean = false,
    ): SendDraftToAgentWithRuntimeEvidenceResult {
        require(itemIds.isNotEmpty()) { "itemIds must not be empty" }
        val uniqueItemIds = itemIds.distinct()
        val key = HandoffKey(sessionId, uniqueItemIds.sorted(), draftOnly)
        val owned = CompletableDeferred<SendDraftToAgentWithRuntimeEvidenceResult>()
        val shared = inFlight.putIfAbsent(key, owned)
        if (shared != null) return shared.await()

        try {
            val result = execute(sessionId, uniqueItemIds, draftOnly)
            owned.complete(result)
            return result
        } catch (cancelled: CancellationException) {
            owned.cancel(cancelled)
            throw cancelled
        } catch (failure: Throwable) {
            owned.completeExceptionally(failure)
            throw failure
        } finally {
            inFlight.remove(key, owned)
        }
    }

    private suspend fun execute(
        sessionId: String,
        itemIds: List<String>,
        draftOnly: Boolean,
    ): SendDraftToAgentWithRuntimeEvidenceResult {
        val before = readSession(sessionId)
        val screens = selectedScreens(before, sessionId, itemIds, draftOnly)
        val runtimeEvidence = when (before.runtimeEvidencePolicy) {
            RuntimeEvidencePolicy.AUTO_ON_HANDOFF -> if (screens.size > 1) {
                RuntimeEvidenceCaptureResult.skipped("multiple_screens")
            } else {
                collect(autoRequest(before, itemIds, screens.single()))
            }

            RuntimeEvidencePolicy.MANUAL -> RuntimeEvidenceCaptureResult.skipped("manual")

            RuntimeEvidencePolicy.OFF -> RuntimeEvidenceCaptureResult.skipped("off")
        }
        val finalSession = readSession(sessionId)
        if (selectedScreens(finalSession, sessionId, itemIds, draftOnly) != screens) selectionChanged()
        val prompt = render(finalSession, itemIds).trimEnd() + runtimeEvidenceAttemptBlock(runtimeEvidence)
        val sent = markSent(sessionId, prompt, itemIds, draftOnly)
        return SendDraftToAgentWithRuntimeEvidenceResult(
            session = sent,
            prompt = prompt,
            runtimeEvidence = runtimeEvidence,
        )
    }

    private fun selectedScreens(session: SessionDto, sessionId: String, itemIds: List<String>, draftOnly: Boolean): Set<String> {
        require(session.sessionId == sessionId) { "Feedback session mismatch" }
        if (session.items.isEmpty()) throw FeedbackSessionException("NO_DRAFT_FEEDBACK: No draft feedback items to send")
        val items = session.requireHandoffSelection(itemIds, draftOnly)
        val screens = items.map { it.screenId }.toSet()
        if (!session.screens.map { it.screenId }.containsAll(screens)) selectionChanged()
        return screens
    }

    private fun autoRequest(session: SessionDto, itemIds: List<String>, screenId: String): RuntimeEvidenceCaptureRequest = RuntimeEvidenceCaptureRequest(
        sessionId = session.sessionId,
        itemIds = itemIds,
        screenId = screenId,
        preset = RuntimeEvidencePreset.BASELINE,
        trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO,
    )

    private fun runtimeEvidenceAttemptBlock(result: RuntimeEvidenceCaptureResult): String = buildString {
        append("\n\nruntimeEvidenceAttempt:\n")
        append("  attempted=").append(result.attempted).append('\n')
        append("  status=").append(result.status?.name?.lowercase() ?: "skipped").append('\n')
        result.failureReason?.let { append("  failure=").append(it.name.lowercase()).append('\n') }
        val skipped = when (result.skippedReason) {
            "multiple_screens" -> "multiple_screens"
            "manual" -> "manual"
            "off" -> "off"
            null -> null
            else -> "skipped"
        }
        skipped?.let { append("  reason=").append(it).append('\n') }
        result.warnings.distinct().take(MAX_ATTEMPT_WARNINGS).forEach { warning ->
            append("  warning=").append(warning.name.lowercase()).append('\n')
        }
    }

    private data class HandoffKey(
        val sessionId: String,
        val itemIds: List<String>,
        val draftOnly: Boolean,
    )

    private companion object {
        const val MAX_ATTEMPT_WARNINGS = 8
    }
}
