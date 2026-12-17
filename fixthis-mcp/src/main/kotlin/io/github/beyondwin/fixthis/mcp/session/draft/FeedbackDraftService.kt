package io.github.beyondwin.fixthis.mcp.session.draft

import io.github.beyondwin.fixthis.compose.core.model.FixThisRect
import io.github.beyondwin.fixthis.compose.core.model.TargetReliabilityWarning
import io.github.beyondwin.fixthis.compose.core.target.TargetReliabilityCalculator
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDraftDto
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDto
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationStatusDto
import io.github.beyondwin.fixthis.mcp.session.dto.FeedbackTargetType
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotDto
import io.github.beyondwin.fixthis.mcp.session.handoff.FeedbackQueueFormatter
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionException
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionStore
import io.github.beyondwin.fixthis.mcp.session.preview.FeedbackPreviewSnapshot
import io.github.beyondwin.fixthis.mcp.session.preview.PreviewFingerprintPolicy
import io.github.beyondwin.fixthis.mcp.session.preview.PreviewRecord
import io.github.beyondwin.fixthis.mcp.session.preview.PreviewSaveReservationTracker
import io.github.beyondwin.fixthis.mcp.session.preview.PreviewSaveSlot
import io.github.beyondwin.fixthis.mcp.session.preview.PreviewSnapshotCache
import io.github.beyondwin.fixthis.mcp.session.preview.ScreenshotArtifactPromoter
import io.github.beyondwin.fixthis.mcp.session.target.TargetEvidenceService
import kotlinx.coroutines.runBlocking

internal data class PreviewFeedbackSaveReservation(
    val sessionId: String,
    val previewId: String,
    val workspaceId: String?,
    val items: List<AnnotationDraftDto>,
    val allowBlankComments: Boolean,
    val inFlightKey: String,
    val preview: PreviewRecord,
    val frozenFingerprintSource: String,
)

internal data class PreviewFrozenFingerprint(
    val value: String?,
    val source: String,
)

@Suppress("MaxLineLength")
internal fun PreviewFeedbackSaveReservation.serverFrozenFingerprint(): PreviewFrozenFingerprint = PreviewFrozenFingerprint(
    value = preview.snapshot.screen.fingerprint,
    source = frozenFingerprintSource,
)

internal data class PreviewSaveFingerprintCheck(
    val frozenFingerprint: String? = null,
    val currentFingerprint: String? = null,
    val forceMismatchOverride: Boolean = false,
    val frozenFingerprintSource: String = "client",
    val clientFrozenFingerprintMismatched: Boolean = false,
)

internal data class PreviewFeedbackSaveResult(
    val session: SessionDto,
    val fingerprintUnavailableReason: String?,
)

internal class PreviewFeedbackRequestValidationException(
    message: String,
    cause: Throwable? = null,
) : IllegalArgumentException(message, cause)

class FeedbackDraftService(
    private val store: FeedbackSessionStore,
    private val previewCache: PreviewSnapshotCache,
    private val targetEvidenceService: TargetEvidenceService,
    private val screenshotArtifactPromoter: ScreenshotArtifactPromoter,
) {
    private val previewSaveReservations = PreviewSaveReservationTracker(previewCache)

    fun addAreaFeedback(
        sessionId: String,
        screenId: String,
        bounds: FixThisRect,
        comment: String,
    ): AnnotationDto {
        val session = store.getSession(sessionId)
        val screen = session.screens.firstOrNull { it.screenId == screenId }
            ?: throw FeedbackSessionException("SCREEN_NOT_FOUND: Unknown screen: $screenId")
        val item = targetEvidenceService.buildFeedbackItem(
            screen = screen,
            sourceIndex = null,
            targetType = FeedbackTargetType.AREA,
            bounds = bounds,
            nodeUid = null,
            comment = comment,
            allowBlankComment = true,
            writtenStatus = AnnotationStatusDto.READY,
        )
        return store.addItem(sessionId, item)
    }

    suspend fun addFeedbackItem(
        sessionId: String,
        screenId: String,
        targetType: FeedbackTargetType,
        bounds: FixThisRect,
        nodeUid: String?,
        comment: String,
    ): AnnotationDto {
        val session = store.getSession(sessionId)
        val screen = session.screens.firstOrNull { it.screenId == screenId }
            ?: throw FeedbackSessionException("SCREEN_NOT_FOUND: Unknown screen: $screenId")
        val validatedTarget = targetEvidenceService.validateFeedbackTarget(
            screen = screen,
            targetType = targetType,
            bounds = bounds,
            nodeUid = nodeUid,
            comment = comment,
            allowBlankComment = false,
        )
        val sourceIndex = targetEvidenceService.readSourceIndexOrNull(session.packageName, screen)
        val item = targetEvidenceService.buildFeedbackItem(
            screen = screen,
            sourceIndex = sourceIndex,
            validatedTarget = validatedTarget,
            comment = comment,
            writtenStatus = AnnotationStatusDto.OPEN,
        )
        return store.addItem(sessionId, item)
    }

    @Suppress("LongParameterList")
    fun savePreviewFeedbackItems(
        sessionId: String,
        previewId: String,
        items: List<AnnotationDraftDto>,
        fallbackScreen: SnapshotDto? = null,
        allowBlankComments: Boolean = true,
        workspaceId: String? = null,
        frozenFingerprint: String? = null,
        currentFingerprint: String? = null,
        forceMismatchOverride: Boolean = false,
    ): SessionDto = savePreviewFeedbackItemsWithMetadata(
        sessionId = sessionId,
        previewId = previewId,
        items = items,
        fallbackScreen = fallbackScreen,
        allowBlankComments = allowBlankComments,
        workspaceId = workspaceId,
        frozenFingerprint = frozenFingerprint,
        currentFingerprint = currentFingerprint,
        forceMismatchOverride = forceMismatchOverride,
    ).session

    @Suppress("LongParameterList")
    internal fun savePreviewFeedbackItemsWithMetadata(
        sessionId: String,
        previewId: String,
        items: List<AnnotationDraftDto>,
        fallbackScreen: SnapshotDto? = null,
        allowBlankComments: Boolean = true,
        workspaceId: String? = null,
        frozenFingerprint: String? = null,
        currentFingerprint: String? = null,
        forceMismatchOverride: Boolean = false,
    ): PreviewFeedbackSaveResult {
        val reservation = preparePreviewFeedbackSave(
            sessionId = sessionId,
            previewId = previewId,
            items = items,
            fallbackScreen = fallbackScreen,
            allowBlankComments = allowBlankComments,
            workspaceId = workspaceId,
        )
        return commitPreviewFeedbackSaveWithMetadata(
            reservation = reservation,
            fingerprintCheck = PreviewSaveFingerprintCheck(
                frozenFingerprint = frozenFingerprint,
                currentFingerprint = currentFingerprint,
                forceMismatchOverride = forceMismatchOverride,
            ),
        )
    }

    @Suppress("LongParameterList")
    internal fun preparePreviewFeedbackSave(
        sessionId: String,
        previewId: String,
        items: List<AnnotationDraftDto>,
        fallbackScreen: SnapshotDto? = null,
        allowBlankComments: Boolean = true,
        workspaceId: String? = null,
    ): PreviewFeedbackSaveReservation {
        requirePreviewFeedbackRequest(items.isNotEmpty()) { "At least one feedback item is required" }
        if (!allowBlankComments) {
            requirePreviewFeedbackRequest(items.none { it.comment.isBlank() }) { "Feedback comment must not be blank" }
        }
        val slot = reservePreviewSave(sessionId, previewId, fallbackScreen)

        return try {
            val preview = slot.cachedPreview ?: run {
                val fallback = checkNotNull(fallbackScreen) {
                    "PREVIEW_NOT_FOUND guard above must have rejected a null fallbackScreen"
                }
                validatePreviewPendingItems(fallback, items, allowBlankComments)
                fallbackPreviewRecord(sessionId, previewId, fallback)
            }
            if (slot.cachedPreview != null) {
                validatePreviewPendingItems(preview.snapshot.screen, items, allowBlankComments)
            }
            PreviewFeedbackSaveReservation(
                sessionId = sessionId,
                previewId = previewId,
                workspaceId = workspaceId?.takeIf { it.isNotBlank() },
                items = items,
                allowBlankComments = allowBlankComments,
                inFlightKey = slot.inFlightKey,
                preview = preview,
                frozenFingerprintSource = if (slot.cachedPreview != null) "previewCache" else "fallbackScreen",
            )
        } catch (error: Throwable) {
            releasePreviewSaveReservation(slot.inFlightKey)
            throw error
        }
    }

    private fun reservePreviewSave(
        sessionId: String,
        previewId: String,
        fallbackScreen: SnapshotDto?,
    ): PreviewSaveSlot = previewSaveReservations.reserve(sessionId, previewId, fallbackScreen)

    internal fun commitPreviewFeedbackSave(
        reservation: PreviewFeedbackSaveReservation,
        fingerprintCheck: PreviewSaveFingerprintCheck = PreviewSaveFingerprintCheck(),
    ): SessionDto = commitPreviewFeedbackSaveWithMetadata(
        reservation = reservation,
        fingerprintCheck = fingerprintCheck,
    ).session

    internal fun commitPreviewFeedbackSaveWithMetadata(
        reservation: PreviewFeedbackSaveReservation,
        fingerprintCheck: PreviewSaveFingerprintCheck = PreviewSaveFingerprintCheck(),
    ): PreviewFeedbackSaveResult = try {
        PreviewFingerprintPolicy.enforce(fingerprintCheck)
        val fingerprintUnavailableReason = PreviewFingerprintPolicy.unavailableReason(fingerprintCheck)
        val eventMetadata = PreviewFingerprintPolicy.eventMetadata(
            fingerprintCheck = fingerprintCheck,
            fingerprintUnavailableReason = fingerprintUnavailableReason,
        )
        val preview = reservation.preview
        val feedbackItems = feedbackItemsForReservation(
            reservation = reservation,
            preview = preview,
            fingerprintCheck = fingerprintCheck,
            fingerprintUnavailableReason = fingerprintUnavailableReason,
        )
        val persistedScreen = screenshotArtifactPromoter.promote(
            projectRoot = preview.projectRoot,
            sessionId = reservation.sessionId,
            screen = preview.snapshot.screen,
        )
        val updated = store.addScreenWithItems(
            reservation.sessionId,
            persistedScreen,
            feedbackItems,
            eventMetadata = eventMetadata,
        )
        val removedPreview = previewSaveReservations.complete(
            sessionId = reservation.sessionId,
            previewId = reservation.previewId,
            inFlightKey = reservation.inFlightKey,
        )
        removedPreview?.deletePreviewCacheDirectory()
        PreviewFeedbackSaveResult(updated, fingerprintUnavailableReason)
    } catch (error: Throwable) {
        cancelPreviewFeedbackSave(reservation)
        throw error
    }

    private fun feedbackItemsForReservation(
        reservation: PreviewFeedbackSaveReservation,
        preview: PreviewRecord,
        fingerprintCheck: PreviewSaveFingerprintCheck,
        fingerprintUnavailableReason: String?,
    ): List<AnnotationDto> {
        // A frozen preview can outlive the installation it came from.
        val sourceIndex = runBlocking {
            val session = store.getSession(reservation.sessionId)
            targetEvidenceService.readSourceIndexOrNull(session.packageName, preview.snapshot.screen)
        }
        val baseFeedbackItems = reservation.items.map { pending ->
            targetEvidenceService.buildFeedbackItem(
                screen = preview.snapshot.screen,
                sourceIndex = sourceIndex,
                targetType = pending.targetType,
                bounds = pending.bounds,
                nodeUid = pending.nodeUid,
                comment = pending.comment,
                allowBlankComment = reservation.allowBlankComments,
                writtenStatus = pending.status,
                missingNodeContext = "preview",
            ).copy(
                label = pending.label?.takeIf { it.isNotBlank() },
                severity = pending.severity,
                clientWorkspaceId = reservation.workspaceId,
                clientDraftItemId = pending.draftItemId?.takeIf { it.isNotBlank() },
            )
        }
        val reliabilityWarnings = previewReliabilityWarnings(fingerprintCheck, fingerprintUnavailableReason)
        return baseFeedbackItems.map { item ->
            if (reliabilityWarnings.isEmpty()) {
                item
            } else {
                item.copy(
                    targetReliability = TargetReliabilityCalculator.addWarnings(
                        item.targetReliability,
                        reliabilityWarnings,
                    ),
                )
            }
        }
    }

    private fun previewReliabilityWarnings(
        fingerprintCheck: PreviewSaveFingerprintCheck,
        fingerprintUnavailableReason: String?,
    ): List<TargetReliabilityWarning> = PreviewFingerprintPolicy.reliabilityWarnings(
        fingerprintCheck = fingerprintCheck,
        fingerprintUnavailableReason = fingerprintUnavailableReason,
    )

    internal fun cancelPreviewFeedbackSave(reservation: PreviewFeedbackSaveReservation) {
        releasePreviewSaveReservation(reservation.inFlightKey)
    }

    private fun releasePreviewSaveReservation(inFlightKey: String) {
        previewSaveReservations.release(inFlightKey)
    }

    private fun validatePreviewPendingItems(
        screen: SnapshotDto,
        items: List<AnnotationDraftDto>,
        allowBlankComments: Boolean,
    ) {
        try {
            items.forEach { pending ->
                targetEvidenceService.validateFeedbackTarget(
                    screen = screen,
                    targetType = pending.targetType,
                    bounds = pending.bounds,
                    nodeUid = pending.nodeUid,
                    comment = pending.comment,
                    allowBlankComment = allowBlankComments,
                    missingNodeContext = "preview",
                )
            }
        } catch (error: IllegalArgumentException) {
            throw error.asValidationException()
        }
    }

    private inline fun requirePreviewFeedbackRequest(value: Boolean, lazyMessage: () -> String) {
        if (!value) {
            throw PreviewFeedbackRequestValidationException(lazyMessage())
        }
    }

    private fun IllegalArgumentException.asValidationException(): PreviewFeedbackRequestValidationException = if (
        this is PreviewFeedbackRequestValidationException
    ) {
        this
    } else {
        PreviewFeedbackRequestValidationException(message ?: "Invalid feedback item request", this)
    }

    fun clearDraftItems(sessionId: String): SessionDto = store.clearDraftItems(sessionId)

    fun sendDraftToAgent(
        sessionId: String,
        prompt: String? = null,
        targetItemIds: List<String>? = null,
        draftOnly: Boolean = false,
    ): SessionDto = store.sendDraftToAgent(
        sessionId,
        markdownSnapshot = prompt?.takeIf { it.isNotBlank() } ?: FeedbackQueueFormatter.toMarkdown(store.getSession(sessionId)),
        targetItemIds = targetItemIds,
        draftOnly = draftOnly,
    )

    fun markReadyForAgent(sessionId: String): SessionDto = store.markReadyForAgent(sessionId)

    private fun fallbackPreviewRecord(sessionId: String, previewId: String, screen: SnapshotDto): PreviewRecord {
        val session = store.getSession(sessionId)
        val sanitizedScreen = screen.withExistingScreenshotArtifactsOnly()
        return PreviewRecord(
            sessionId = sessionId,
            projectRoot = session.projectRoot,
            snapshot = FeedbackPreviewSnapshot(previewId = previewId, screen = sanitizedScreen),
            sourceIndex = null,
        )
    }

    private fun PreviewRecord.deletePreviewCacheDirectory() {
        val previewRoot = java.io.File(projectRoot, ".fixthis/preview-cache/$sessionId").canonicalFile
        val previewDirectory = java.io.File(previewRoot, snapshot.previewId).canonicalFile
        if (previewDirectory.toPath().startsWith(previewRoot.toPath())) {
            previewDirectory.deleteRecursively()
        }
    }

    private fun SnapshotDto.withExistingScreenshotArtifactsOnly(): SnapshotDto {
        val screenshot = screenshot ?: return this
        fun existingPath(path: String?): String? = path?.takeIf { it.isNotBlank() }?.takeIf { java.io.File(it).isFile }
        return copy(
            screenshot = screenshot.copy(
                desktopFullPath = existingPath(screenshot.desktopFullPath),
                desktopCropPath = existingPath(screenshot.desktopCropPath),
            ),
        )
    }
}
