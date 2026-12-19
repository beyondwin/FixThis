package io.github.beyondwin.fixthis.mcp.session.runtime

import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceCapabilities
import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceContext
import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceKind
import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceResult
import io.github.beyondwin.fixthis.mcp.session.bridge.RuntimeEvidenceBridge
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.dto.SessionStatusDto
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

internal class RuntimeEvidenceCollector(
    private val bridge: RuntimeEvidenceBridge,
    private val deadlineMillis: Long,
) {
    @Suppress("LongParameterList")
    suspend fun collectBounded(
        packageName: String,
        preset: RuntimeEvidencePreset,
        screenCapturedAt: Long,
        collectionContext: RuntimeEvidenceCollectionContext,
        deviceSerial: String,
        budget: RuntimeEvidenceDeadline,
    ): RuntimeEvidenceCollectorBatch {
        val requestedKinds = preset.runtimeEvidenceKinds()
        val completed = ConcurrentHashMap<CliRuntimeEvidenceKind, CliRuntimeEvidenceResult>()
        requestedKinds.mapNotNull {
            syntheticRuntimeEvidenceResult(it, collectionContext.context, collectionContext.capabilities)
        }.forEach { completed[it.kind] = it }
        val runnable = requestedKinds.filterNot(completed::containsKey)
        val remaining = budget.remainingMillis()
        val collectorBudget = (remaining - endContextReserve(deadlineMillis - remaining)).coerceAtLeast(1L)
        val completedWithinDeadline = withTimeoutOrNull(collectorBudget) {
            supervisorScope {
                runnable.map { kind ->
                    async {
                        val result = RuntimeEvidenceCaptureRuntime.collect {
                            collectWithRetry(packageName, deviceSerial, kind, screenCapturedAt)
                        }
                        completed[kind] = result
                    }
                }.awaitAll()
            }
            true
        } ?: false
        return RuntimeEvidenceCollectorBatch(
            requestedKinds.map { kind -> completed[kind] ?: runtimeEvidenceTimeoutResult(kind) },
            timedOut = !completedWithinDeadline,
        )
    }

    suspend fun capabilitiesOrEmpty(
        context: CliRuntimeEvidenceContext,
        budget: RuntimeEvidenceDeadline,
    ): CliRuntimeEvidenceCapabilities = try {
        withTimeoutOrNull(budget.remainingMillis().coerceAtLeast(1L)) {
            runInterruptible(Dispatchers.IO) { bridge.capabilitiesForCapture(context) }
        } ?: CliRuntimeEvidenceCapabilities(false, emptySet())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        CliRuntimeEvidenceCapabilities(false, emptySet())
    }

    suspend fun endContextWithinReserve(
        packageName: String,
        deviceSerial: String,
        budget: RuntimeEvidenceDeadline,
    ): RuntimeEvidenceEndContextOutcome {
        val remaining = budget.remainingMillis()
        return if (remaining <= 0) {
            RuntimeEvidenceEndContextOutcome.TimedOut
        } else {
            try {
                withTimeoutOrNull(remaining) {
                    bridge.contextForDevice(packageName, deviceSerial)
                }
                    ?.let(RuntimeEvidenceEndContextOutcome::Available)
                    ?: RuntimeEvidenceEndContextOutcome.TimedOut
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                RuntimeEvidenceEndContextOutcome.Unavailable
            }
        }
    }

    private suspend fun collectWithRetry(
        packageName: String,
        deviceSerial: String,
        kind: CliRuntimeEvidenceKind,
        screenCapturedAt: Long,
    ): CliRuntimeEvidenceResult {
        val first = collectAttempt(packageName, deviceSerial, kind, screenCapturedAt)
        return if (first.isTransientRuntimeEvidenceFailure()) {
            collectAttempt(packageName, deviceSerial, kind, screenCapturedAt)
        } else {
            first
        }
    }

    private suspend fun collectAttempt(
        packageName: String,
        deviceSerial: String,
        kind: CliRuntimeEvidenceKind,
        screenCapturedAt: Long,
    ): CliRuntimeEvidenceResult = try {
        bridge.collectForDevice(packageName, deviceSerial, kind, screenCapturedAt)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        runtimeEvidenceBridgeFailureResult(kind)
    }

    /**
     * The end check repeats the start check, so it needs about as long, plus time to save.
     * Without that time a slow device loses the evidence that was already collected.
     */
    private fun endContextReserve(startContextMillis: Long): Long {
        val minimum = (deadlineMillis / END_CONTEXT_RESERVE_DIVISOR).coerceIn(1L, END_CONTEXT_RESERVE_MILLIS)
        return (startContextMillis + startContextMillis / END_CONTEXT_MARGIN_DIVISOR).coerceIn(minimum, maxOf(minimum, deadlineMillis / END_CONTEXT_RESERVE_MAX_DIVISOR))
    }
}

internal data class RuntimeEvidencePayload(
    val captureId: String,
    val screenCapturedAt: Long,
    val captureStartedAt: Long,
    val proximity: RuntimeEvidenceProximity,
    val batch: RuntimeEvidenceCollectorBatch,
    val summaries: List<RuntimeEvidenceSummary>,
    val warnings: MutableSet<RuntimeEvidenceWarning>,
    val artifacts: List<RuntimeEvidenceArtifactInput>,
)

internal data class RuntimeEvidenceCollectorBatch(
    val results: List<CliRuntimeEvidenceResult>,
    val timedOut: Boolean,
)

internal data class RuntimeEvidenceCollectionContext(
    val context: CliRuntimeEvidenceContext,
    val capabilities: CliRuntimeEvidenceCapabilities,
)

internal data class RuntimeEvidenceContextDrift(
    val invalid: Boolean,
    val fingerprintChanged: Boolean = false,
    val warnings: Set<RuntimeEvidenceWarning> = emptySet(),
)

internal sealed interface RuntimeEvidenceEndContextOutcome {
    data class Available(val context: CliRuntimeEvidenceContext) : RuntimeEvidenceEndContextOutcome
    data object TimedOut : RuntimeEvidenceEndContextOutcome
    data object Unavailable : RuntimeEvidenceEndContextOutcome
}

internal data class RuntimeEvidenceAttachmentContext(
    val session: SessionDto,
    val request: RuntimeEvidenceCaptureRequest,
    val startContext: CliRuntimeEvidenceContext,
    val drift: RuntimeEvidenceContextDrift,
    val completedAt: Long,
)

internal sealed interface RuntimeEvidenceCommitOutcome {
    data class Succeeded(val bundle: CommittedRuntimeEvidenceBundle) : RuntimeEvidenceCommitOutcome
    data class Failed(val reason: RuntimeEvidenceFailureReason) : RuntimeEvidenceCommitOutcome
}

internal class RuntimeEvidenceDeadline(timeoutMillis: Long) {
    private val deadlineNanos = System.nanoTime() + timeoutMillis * NANOS_PER_MILLISECOND

    fun remainingMillis(): Long = ((deadlineNanos - System.nanoTime()) / NANOS_PER_MILLISECOND).coerceAtLeast(0L)

    private companion object {
        const val NANOS_PER_MILLISECOND = 1_000_000L
    }
}

internal suspend fun runtimeEvidenceContextOrNull(
    bridge: RuntimeEvidenceBridge,
    packageName: String,
    budget: RuntimeEvidenceDeadline,
): CliRuntimeEvidenceContext? = try {
    withTimeoutOrNull(budget.remainingMillis().coerceAtLeast(1L)) { bridge.context(packageName) }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

internal fun stableRuntimeEvidenceSessionOrNull(
    store: FeedbackSessionStore,
    request: RuntimeEvidenceCaptureRequest,
): SessionDto? = runCatching {
    store.getSession(request.sessionId)
}.getOrNull()?.takeIf { session ->
    val ids = request.itemIds.toSet()
    session.status != SessionStatusDto.CLOSED &&
        session.screens.any { it.screenId == request.screenId } &&
        ids.size == request.itemIds.size &&
        session.items.filter { it.itemId in ids && it.screenId == request.screenId }.map { it.itemId }.toSet() == ids
}

internal fun classifyRuntimeEvidenceDrift(
    store: FeedbackSessionStore,
    start: CliRuntimeEvidenceContext,
    end: CliRuntimeEvidenceContext,
    session: SessionDto,
    request: RuntimeEvidenceCaptureRequest,
): RuntimeEvidenceContextDrift {
    val latest = stableRuntimeEvidenceSessionOrNull(store, request)
    val invalid = start.deviceSerial != end.deviceSerial ||
        installMayHaveChanged(start, end) ||
        start.packageName != end.packageName ||
        !end.packageAvailable ||
        latest == null
    val persistedFingerprint = session.screens.firstOrNull { it.screenId == request.screenId }?.fingerprint
    val fingerprintChanged = fingerprintsDiffer(start.currentScreenFingerprint, end.currentScreenFingerprint) ||
        fingerprintsDiffer(persistedFingerprint, start.currentScreenFingerprint) ||
        fingerprintsDiffer(persistedFingerprint, end.currentScreenFingerprint)
    val warnings = buildSet {
        if (start.pid != end.pid) add(RuntimeEvidenceWarning.PROCESS_RESTARTED)
        if (fingerprintChanged) add(RuntimeEvidenceWarning.CONTEXT_CHANGED)
    }
    return RuntimeEvidenceContextDrift(invalid, fingerprintChanged, warnings)
}

/**
 * A slow device can fail to report the install time at one end. The evidence still comes
 * from the app on screen when the process is the same at both ends.
 */
private fun installMayHaveChanged(start: CliRuntimeEvidenceContext, end: CliRuntimeEvidenceContext): Boolean {
    val unknown = start.installEpochMillis == null || end.installEpochMillis == null
    val sameProcess = start.pid != null && start.pid == end.pid
    return start.installEpochMillis != end.installEpochMillis && !(unknown && sameProcess)
}

private fun fingerprintsDiffer(first: String?, second: String?): Boolean = first != null && second != null && first != second

internal const val DEFAULT_DEADLINE_MILLIS = 2_500L
private const val END_CONTEXT_RESERVE_MILLIS = 500L
private const val END_CONTEXT_RESERVE_DIVISOR = 5L
private const val END_CONTEXT_RESERVE_MAX_DIVISOR = 3L
private const val END_CONTEXT_MARGIN_DIVISOR = 4L
