package io.github.beyondwin.fixthis.mcp.session

import io.github.beyondwin.fixthis.compose.core.model.FixThisNode
import io.github.beyondwin.fixthis.compose.core.model.FixThisRect
import io.github.beyondwin.fixthis.compose.core.model.TargetKind
import io.github.beyondwin.fixthis.compose.core.model.TreeKind
import io.github.beyondwin.fixthis.compose.core.source.SourceIndex
import io.github.beyondwin.fixthis.compose.core.source.SourceIndexEntry
import io.github.beyondwin.fixthis.compose.core.target.TargetEvidenceFactory
import io.github.beyondwin.fixthis.compose.core.target.TargetEvidenceInput
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDto
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationTargetDto
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotDto
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotRootDto
import io.github.beyondwin.fixthis.mcp.session.handoff.FeedbackDelivery
import io.github.beyondwin.fixthis.mcp.session.lifecycle.event.eventlog.EventLogReader
import io.github.beyondwin.fixthis.mcp.session.lifecycle.event.eventlog.EventLogWriter
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionPaths
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionPersistence
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionStore
import io.github.beyondwin.fixthis.mcp.session.preview.PreviewCaptureService
import io.github.beyondwin.fixthis.mcp.session.preview.PreviewSnapshotCache
import io.github.beyondwin.fixthis.mcp.session.source.HostSourceFreshnessProbe
import io.github.beyondwin.fixthis.mcp.session.source.SourceIndexRegistry
import io.github.beyondwin.fixthis.mcp.session.target.TargetEvidenceService
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationArtifactException
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationArtifactStore
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationAssertionDto
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationAssertionKind
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationCaptureStore
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationCheckOutcome
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationCoordinator
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationReceiptDto
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationRequest
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationSessionAccess
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationStartContext
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationVerdict
import io.github.beyondwin.fixthis.mcp.session.verification.VerificationArtifactStoreHooks
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedbackVerificationCoordinatorTest {
    @Test
    fun deletedSecondAssignCannotVerifyFirstOnSameActivity() = withFixture(target = FixtureTarget.DELETED_ASSIGN) { fixture ->
        val before = fixture.store.getSession(fixture.sessionId).items
        val receipt = fixture.verify(targetPresent())
        assertCheck(receipt, "SOURCE_INSTALL_FRESH", FeedbackVerificationCheckOutcome.PASSED)
        assertCheck(receipt, "SCREEN_CONTEXT_MATCH", FeedbackVerificationCheckOutcome.PASSED)
        assertEquals(FeedbackVerificationVerdict.WARN, receipt.verdict)
        assertCheck(receipt, "ASSERTION_WARNING", FeedbackVerificationCheckOutcome.WARNING)
        assertEquals(before, fixture.store.getSession(fixture.sessionId).items)
        assertEquals(receipt, fixture.persistedReceipt())
    }

    @Test
    fun successfulNodeVerificationPersistsBoundedAfterScreenshotThroughService() = withFixture { fixture ->
        val service = fixture.service()

        val receipt = runBlocking {
            service.verifyFeedback(
                sessionId = fixture.sessionId,
                itemId = fixture.itemId,
                assertions = listOf(targetPresent(), textPresent("Pay now")),
            )
        }

        assertEquals(FeedbackVerificationVerdict.PASS, receipt.verdict)
        assertEquals(receipt, fixture.persistedReceipt())
        assertEquals("MainActivity", receipt.currentActivity)
        assertEquals(fixture.installedAt, receipt.installedAtEpochMillis)
        assertTrue(receipt.checks.size <= 16)
        assertTrue(receipt.checks.all { it.message.length <= 512 })
        val afterPath = assertNotNull(receipt.afterScreenshot?.desktopFullPath)
        assertTrue(File(afterPath).isFile)
        assertTrue(afterPath.endsWith("/verification/${receipt.receiptId}/after.png"))
        assertNull(receipt.afterScreenshot.fullPath)
        assertNull(receipt.afterScreenshot.cropPath)
        assertFalse(fixture.captureDirectory(receipt.receiptId).exists())
    }

    @Test
    fun appUnavailablePersistsFailWithoutCaptureOrArtifact() = withFixture { fixture ->
        fixture.bridge.statusError = IOException("device offline")

        val receipt = fixture.verify()

        assertFail(receipt, "APP_UNAVAILABLE")
        assertEquals(0, fixture.bridge.captureCount)
        assertNull(receipt.afterScreenshot)
        assertEquals(receipt, fixture.persistedReceipt())
    }

    @Test
    fun capturedScreenWithoutActivityPersistsAppUnavailableFail() = withFixture { fixture ->
        fixture.bridge.captureActivity = null

        val receipt = fixture.verify()

        assertFail(receipt, "APP_UNAVAILABLE")
        assertEquals(receipt, fixture.persistedReceipt())
    }

    @Test
    fun returnedPackageMismatchPersistsFailAndDoesNotCapture() = withFixture { fixture ->
        fixture.bridge.statusPackageName = "other.app"

        val receipt = fixture.verify()

        assertFail(receipt, "PACKAGE_MISMATCH")
        assertEquals(0, fixture.bridge.captureCount)
        assertEquals(receipt, fixture.persistedReceipt())
    }

    @Test
    fun staleInstallPersistsFailReceipt() = withFixture { fixture ->
        assertTrue(fixture.sourceFile.setLastModified(fixture.installedAt + 1_000L))

        val receipt = fixture.verify()

        assertFail(receipt, "SOURCE_INSTALL_STALE")
        assertEquals(receipt, fixture.persistedReceipt())
    }

    @Test
    fun unavailableInstallFreshnessProducesWarnNotPass() = withFixture { fixture ->
        fixture.bridge.installEpochMillis = null

        val receipt = fixture.verify(textPresent("Pay now"))

        assertEquals(FeedbackVerificationVerdict.WARN, receipt.verdict)
        assertCheck(receipt, "INSTALL_FRESHNESS_UNKNOWN", FeedbackVerificationCheckOutcome.WARNING)
        assertEquals(receipt, fixture.persistedReceipt())
    }

    @Test
    fun partiallyUnresolvedSourceIndexProducesFreshnessUnknownWarnNotPass() = withFixture { fixture ->
        fixture.bridge.sourceIndex = SourceIndex(
            entries = listOf(
                SourceIndexEntry(
                    file = SOURCE_PATH,
                    line = 1,
                    text = listOf("Pay now"),
                    testTags = listOf("pay"),
                    activityNames = listOf("MainActivity"),
                ),
                SourceIndexEntry(
                    file = "src/main/kotlin/MissingScreen.kt",
                    line = 1,
                    text = listOf("Missing"),
                ),
            ),
        )

        val receipt = fixture.verify(textPresent("Pay now"))

        assertEquals(FeedbackVerificationVerdict.WARN, receipt.verdict)
        assertCheck(receipt, "INSTALL_FRESHNESS_UNKNOWN", FeedbackVerificationCheckOutcome.WARNING)
        assertEquals(receipt, fixture.persistedReceipt())
    }

    @Test
    fun knownDifferentScreenContextPersistsFail() = withFixture { fixture ->
        fixture.bridge.statusActivity = "OtherActivity"
        fixture.bridge.captureActivity = "OtherActivity"

        val receipt = fixture.verify()

        assertFail(receipt, "SCREEN_CONTEXT_MISMATCH")
        assertEquals(receipt, fixture.persistedReceipt())
    }

    @Test
    fun unavailableBaselineScreenIdentityProducesWarn() = withFixture(baselineActivity = null) { fixture ->
        val receipt = fixture.verify()

        assertEquals(FeedbackVerificationVerdict.WARN, receipt.verdict)
        assertCheck(receipt, "SCREEN_CONTEXT_UNKNOWN", FeedbackVerificationCheckOutcome.WARNING)
    }

    @Test
    fun visualAreaRequiresManualReviewAndNeverPasses() = withFixture(target = FixtureTarget.AREA) { fixture ->
        val receipt = fixture.verify(
            targetPresent(),
            textPresent("Pay").copy(role = null),
            FeedbackVerificationAssertionDto(FeedbackVerificationAssertionKind.TEXT_ABSENT, "Pay"),
        )
        assertEquals(3, receipt.checks.count { it.kind == "ASSERTION_WARNING" && it.outcome == FeedbackVerificationCheckOutcome.WARNING })
        assertEquals(FeedbackVerificationVerdict.WARN, receipt.verdict)
        assertCheck(receipt, "MANUAL_VISUAL_REVIEW_REQUIRED", FeedbackVerificationCheckOutcome.WARNING)
    }

    @Test
    fun contextRaceDeletesPromotedArtifactAndCreatesNoReceipt() = withFixture(
        artifactHooks = { fixture ->
            VerificationArtifactStoreHooks(
                beforePromotion = {
                    fixture.store.claimFeedback(fixture.sessionId, fixture.itemId, "raced")
                },
            )
        },
    ) { fixture ->
        val failure = assertFailsWith<RuntimeException> { fixture.verify() }

        assertTrue(failure.message.orEmpty().startsWith("VERIFICATION_CONTEXT_CHANGED:"), failure.message)
        fixture.assertNoReceiptOrOwnedArtifacts()
    }

    @Test
    fun invalidRequestCreatesNoReceiptOrVerificationArtifacts() = withFixture { fixture ->
        val failure = assertFailsWith<IllegalArgumentException> {
            fixture.verify(textPresent("x".repeat(257)))
        }

        assertTrue(failure.message.orEmpty().startsWith("VERIFICATION_ASSERTIONS_INVALID:"), failure.message)
        fixture.assertNoReceiptOrOwnedArtifacts()
    }

    @Test
    fun artifactPromotionFailureCleansTemporaryCaptureAndCreatesNoReceipt() = withFixture(
        artifactHooks = {
            VerificationArtifactStoreHooks(
                beforePromotion = { throw IOException("promotion blocked") },
            )
        },
    ) { fixture ->
        val failure = assertFailsWith<FeedbackVerificationArtifactException> { fixture.verify() }

        assertTrue(failure.message.orEmpty().startsWith("VERIFICATION_ARTIFACT_FAILED:"), failure.message)
        fixture.assertNoReceiptOrOwnedArtifacts()
    }

    @Test
    fun eventAppendFailureDeletesPromotedArtifactAndCreatesNoReceipt() = withFixture(
        eventWriterFailure = true,
    ) { fixture ->
        assertFailsWith<RuntimeException> { fixture.verify() }

        fixture.assertNoReceiptOrOwnedArtifacts()
    }

    @Test
    fun durableReceiptSurvivesSnapshotSaveFailureAndRestartWithArtifact() = withFixture(
        artifactHooks = { fixture ->
            VerificationArtifactStoreHooks(
                beforePromotion = fixture::blockNextSessionSnapshotSave,
            )
        },
    ) { fixture ->
        val receipt = fixture.verify()
        val afterPath = assertNotNull(receipt.afterScreenshot?.desktopFullPath)

        assertEquals(receipt, fixture.persistedReceipt())
        assertTrue(File(afterPath).isFile)

        val replayed = fixture.restoreSnapshotAndReopen().getSession(fixture.sessionId)

        assertEquals(listOf(receipt), replayed.verificationReceipts)
        assertTrue(File(afterPath).isFile)
    }

    @Test
    fun preExistingCaptureDirectoryIsRefusedWithoutDeletingSentinel() = withFixture { fixture ->
        val sentinel = fixture.captureDirectory().resolve("sentinel.txt").apply {
            parentFile.mkdirs()
            writeText("keep")
        }

        val failure = assertFailsWith<FeedbackVerificationArtifactException> { fixture.verify() }

        assertTrue(failure.message.orEmpty().startsWith("VERIFICATION_ARTIFACT_FAILED:"), failure.message)
        assertEquals("keep", sentinel.readText())
        assertTrue(fixture.store.getSession(fixture.sessionId).verificationReceipts.isEmpty())
    }

    @Test
    fun mismatchedPersistedProjectRootIsRefusedWithoutTouchingItsCapturePath() = withFixture { fixture ->
        val tamperedRoot = Files.createTempDirectory("feedback-verification-tampered-").toFile()
        try {
            val sentinel = tamperedRoot
                .resolve(".fixthis/preview-cache/${fixture.sessionId}/verification-$RECEIPT_ID/sentinel.txt")
                .apply {
                    parentFile.mkdirs()
                    writeText("keep")
                }
            fixture.tamperProjectRoot(tamperedRoot)

            val failure = assertFailsWith<FeedbackVerificationArtifactException> { fixture.verify() }

            assertTrue(failure.message.orEmpty().contains("project root"), failure.message)
            assertEquals("keep", sentinel.readText())
            assertEquals(0, fixture.bridge.captureCount)
            assertTrue(fixture.store.getSession(fixture.sessionId).verificationReceipts.isEmpty())
        } finally {
            tamperedRoot.deleteRecursively()
        }
    }

    @Test
    fun reinstallDoesNotReusePriorSourceIndexToAuthorizePass() = withFixture { fixture ->
        val first = fixture.verify()
        assertEquals(FeedbackVerificationVerdict.PASS, first.verdict)
        assertEquals(1, fixture.bridge.readSourceIndexCount)

        fixture.bridge.installEpochMillis = fixture.installedAt + 10_000L
        fixture.bridge.sourceIndex = SourceIndex(entries = emptyList())

        val second = fixture.verify()

        assertEquals(FeedbackVerificationVerdict.WARN, second.verdict)
        assertCheck(second, "INSTALL_FRESHNESS_UNKNOWN", FeedbackVerificationCheckOutcome.WARNING)
        assertEquals(2, fixture.bridge.readSourceIndexCount)
    }

    private fun assertFail(receipt: FeedbackVerificationReceiptDto, kind: String) {
        assertEquals(FeedbackVerificationVerdict.FAIL, receipt.verdict)
        assertCheck(receipt, kind, FeedbackVerificationCheckOutcome.FAILED)
    }

    private fun assertCheck(
        receipt: FeedbackVerificationReceiptDto,
        kind: String,
        outcome: FeedbackVerificationCheckOutcome,
    ) {
        assertTrue(
            receipt.checks.any { it.kind == kind && it.outcome == outcome },
            "Expected $kind/$outcome in ${receipt.checks}",
        )
    }

    private enum class FixtureTarget { NODE, AREA, DELETED_ASSIGN }

    private fun withFixture(
        baselineActivity: String? = "MainActivity",
        target: FixtureTarget = FixtureTarget.NODE,
        eventWriterFailure: Boolean = false,
        artifactHooks: (Fixture) -> VerificationArtifactStoreHooks = { VerificationArtifactStoreHooks() },
        block: (Fixture) -> Unit,
    ) {
        val root = Files.createTempDirectory("feedback-verification-coordinator-").toFile()
        try {
            val fixture = Fixture.create(
                root = root,
                baselineActivity = baselineActivity,
                visualArea = target == FixtureTarget.AREA,
                deletedAssign = target == FixtureTarget.DELETED_ASSIGN,
                eventWriterFailure = eventWriterFailure,
            )
            fixture.artifactStore = FeedbackVerificationArtifactStore(root, hooks = artifactHooks(fixture))
            block(fixture)
        } finally {
            root.deleteRecursively()
        }
    }

    @Suppress("LongParameterList")
    private class Fixture private constructor(
        val root: File,
        val store: FeedbackSessionStore,
        val bridge: FakeFixThisBridge,
        private val paths: FeedbackSessionPaths,
        private val persistence: FeedbackSessionPersistence,
        val sourceFile: File,
        val installedAt: Long,
        val sessionId: String,
        val itemId: String,
        private val targetEvidenceService: TargetEvidenceService,
        private val previewCaptureService: PreviewCaptureService,
    ) {
        lateinit var artifactStore: FeedbackVerificationArtifactStore
        private var receiptSequence = 0
        private var snapshotBeforeFailure: String? = null

        fun service(): FeedbackSessionService = FeedbackSessionService(
            bridge = bridge,
            store = store,
            projectRoot = root.absolutePath,
            defaultPackageName = PACKAGE_NAME,
        )

        fun verify(vararg assertions: FeedbackVerificationAssertionDto): FeedbackVerificationReceiptDto = runBlocking {
            coordinator().verify(
                FeedbackVerificationRequest(
                    sessionId = sessionId,
                    itemId = itemId,
                    assertions = assertions.toList().ifEmpty { listOf(targetPresent()) },
                ),
            )
        }

        fun persistedReceipt(): FeedbackVerificationReceiptDto = store.getSession(sessionId).verificationReceipts.single()

        fun blockNextSessionSnapshotSave() {
            val sessionFile = paths.sessionFile(sessionId)
            snapshotBeforeFailure = sessionFile.readText()
            assertTrue(sessionFile.delete())
            assertTrue(sessionFile.mkdir())
        }

        fun restoreSnapshotAndReopen(): FeedbackSessionStore {
            val sessionFile = paths.sessionFile(sessionId)
            assertTrue(sessionFile.deleteRecursively())
            sessionFile.writeText(checkNotNull(snapshotBeforeFailure))
            return FeedbackSessionStore(
                persistence = persistence,
                eventLogWriterProvider = { EventLogWriter(paths.eventLogDirectory(it)) },
                eventLogReaderProvider = { EventLogReader(paths.eventLogDirectory(it)) },
            )
        }

        fun tamperProjectRoot(projectRoot: File) {
            store.replaceSessionForDomain(
                store.getSession(sessionId).copy(projectRoot = projectRoot.absolutePath),
            )
        }

        fun assertNoReceiptOrOwnedArtifacts() {
            assertTrue(store.getSession(sessionId).verificationReceipts.isEmpty())
            assertFalse(receiptDirectory().exists(), "Promoted receipt directory leaked")
            val verificationRoot = root.resolve(".fixthis/feedback-sessions/$sessionId/verification")
            assertTrue(
                verificationRoot.listFiles().orEmpty().none {
                    it.name.startsWith(".$RECEIPT_ID.tmp-") || it.name == ".$RECEIPT_ID.reserve"
                },
                "Temporary verification artifact leaked: ${verificationRoot.listFiles().orEmpty().toList()}",
            )
            assertFalse(captureDirectory().exists(), "Temporary live capture leaked")
        }

        private fun coordinator(): FeedbackVerificationCoordinator = FeedbackVerificationCoordinator(
            bridge = bridge,
            sessionAccess = object : FeedbackVerificationSessionAccess {
                override fun getSession(sessionId: String): SessionDto = store.getSession(sessionId)

                override fun captureContext(
                    sessionId: String,
                    itemId: String,
                    assertions: List<FeedbackVerificationAssertionDto>,
                ): FeedbackVerificationStartContext = store.captureVerificationContext(sessionId, itemId, assertions)

                override fun validateContext(context: FeedbackVerificationStartContext) {
                    store.validateVerificationContext(context)
                }

                override fun attachReceipt(
                    context: FeedbackVerificationStartContext,
                    receipt: FeedbackVerificationReceiptDto,
                ): SessionDto = store.attachVerificationReceipt(context, receipt)
            },
            previewCaptureService = previewCaptureService,
            targetEvidenceService = targetEvidenceService,
            freshnessProbe = HostSourceFreshnessProbe(root),
            captureStore = FeedbackVerificationCaptureStore(root),
            artifactStore = artifactStore,
            clock = { RECEIPT_TIME },
            idGenerator = { "receipt-${++receiptSequence}" },
        )

        private fun receiptDirectory(): File = root.resolve(".fixthis/feedback-sessions/$sessionId/verification/$RECEIPT_ID")

        fun captureDirectory(receiptId: String = RECEIPT_ID): File = root.resolve(".fixthis/preview-cache/$sessionId/verification-$receiptId")

        companion object {
            @Suppress("LongMethod")
            fun create(
                root: File,
                baselineActivity: String?,
                visualArea: Boolean,
                deletedAssign: Boolean,
                eventWriterFailure: Boolean,
            ): Fixture {
                val first = payButton().copy(testTag = null, text = listOf("Assign"), boundsInWindow = FixThisRect(0f, 0f, 100f, 50f))
                val node = if (deletedAssign) {
                    first.copy(uid = "second", composeNodeId = 2, boundsInWindow = FixThisRect(0f, 300f, 100f, 350f))
                } else {
                    payButton()
                }
                val baseline = if (deletedAssign) listOf(first, node) else listOf(node)
                val captureRoots = listOf(
                    SnapshotRootDto(
                        rootIndex = 0,
                        boundsInWindow = FixThisRect(0f, 0f, 720f, 1600f),
                        mergedNodes = if (deletedAssign) listOf(first) else baseline,
                    ),
                )
                val sourceIndex = SourceIndex(
                    entries = listOf(
                        SourceIndexEntry(
                            file = SOURCE_PATH,
                            line = 1,
                            text = listOf("Pay now"),
                            testTags = listOf("pay"),
                            activityNames = listOf("MainActivity"),
                        ),
                    ),
                )
                val bridge = FakeFixThisBridge(
                    packageName = PACKAGE_NAME,
                    captureRoots = captureRoots,
                    sourceIndex = sourceIndex,
                ).apply {
                    installEpochMillis = INSTALLED_AT
                }
                val paths = FeedbackSessionPaths(root)
                val persistence = FeedbackSessionPersistence(paths)
                var failEventWrites = false
                var now = 1_000L
                var id = 0
                val store = FeedbackSessionStore(
                    clock = { ++now },
                    idGenerator = { "id-${++id}" },
                    persistence = persistence,
                    eventLogWriterProvider = { sessionId ->
                        EventLogWriter(
                            directory = paths.eventLogDirectory(sessionId),
                            onWriteHook = {
                                if (failEventWrites) throw IOException("event disk full")
                            },
                        )
                    },
                    eventLogReaderProvider = { sessionId -> EventLogReader(paths.eventLogDirectory(sessionId)) },
                )
                val sourceFile = root.resolve(SOURCE_PATH).apply {
                    parentFile.mkdirs()
                    writeText("fun PayButton() = Unit")
                    assertTrue(setLastModified(INSTALLED_AT - 1_000L))
                }
                val session = store.openSession(PACKAGE_NAME, root.absolutePath)
                val screen = store.addScreen(
                    session.sessionId,
                    SnapshotDto(
                        screenId = "pending",
                        capturedAtEpochMillis = 500L,
                        activityName = baselineActivity,
                        displayName = "Checkout",
                        roots = listOf(captureRoots.single().copy(mergedNodes = baseline)),
                        sourceIndexAvailable = true,
                        fingerprint = "baseline-fingerprint",
                    ),
                )
                val target = if (visualArea) {
                    AnnotationTargetDto.Area(node.boundsInWindow)
                } else {
                    AnnotationTargetDto.Node(node.uid, node.boundsInWindow)
                }
                val item = store.addItem(
                    session.sessionId,
                    AnnotationDto(
                        itemId = "pending",
                        screenId = screen.screenId,
                        createdAtEpochMillis = 0L,
                        updatedAtEpochMillis = 0L,
                        target = target,
                        selectedNode = node.takeUnless { visualArea },
                        targetEvidence = if (deletedAssign) {
                            TargetEvidenceFactory.build(TargetEvidenceInput(TargetKind.NODE, node, baseline, emptyList()))
                        } else {
                            null
                        },
                        comment = "Verify checkout button",
                        delivery = FeedbackDelivery.DRAFT,
                    ),
                )
                store.sendDraftToAgent(session.sessionId, markdownSnapshot = "handoff")
                store.claimFeedback(session.sessionId, item.itemId, "working")
                failEventWrites = eventWriterFailure
                val targetEvidenceService = TargetEvidenceService(
                    bridge = bridge,
                    sourceIndexRegistry = SourceIndexRegistry(),
                    projectRoot = root,
                )
                val previewCaptureService = PreviewCaptureService(
                    bridge = bridge,
                    store = store,
                    previewCache = PreviewSnapshotCache(3),
                    targetEvidenceService = targetEvidenceService,
                )
                return Fixture(
                    root = root,
                    store = store,
                    bridge = bridge,
                    paths = paths,
                    persistence = persistence,
                    sourceFile = sourceFile,
                    installedAt = INSTALLED_AT,
                    sessionId = session.sessionId,
                    itemId = item.itemId,
                    targetEvidenceService = targetEvidenceService,
                    previewCaptureService = previewCaptureService,
                )
            }

            private fun payButton(): FixThisNode = FixThisNode(
                uid = "pay-button",
                composeNodeId = 1,
                rootIndex = 0,
                treeKind = TreeKind.MERGED,
                boundsInWindow = FixThisRect(20f, 40f, 220f, 120f),
                text = listOf("Pay now"),
                role = "Button",
                testTag = "pay",
            )
        }
    }

    private companion object {
        const val PACKAGE_NAME = "com.test.checkout"
        const val SOURCE_PATH = "src/main/kotlin/CheckoutScreen.kt"
        const val INSTALLED_AT = 1_700_000_000_000L
        const val RECEIPT_TIME = 1_700_000_100_000L
        const val RECEIPT_ID = "receipt-1"

        fun targetPresent(): FeedbackVerificationAssertionDto = FeedbackVerificationAssertionDto(
            kind = FeedbackVerificationAssertionKind.TARGET_PRESENT,
        )

        fun textPresent(value: String): FeedbackVerificationAssertionDto = FeedbackVerificationAssertionDto(
            kind = FeedbackVerificationAssertionKind.TEXT_PRESENT,
            value = value,
            role = "Button",
        )
    }
}
