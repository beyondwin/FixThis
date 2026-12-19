package io.github.beyondwin.fixthis.mcp.session.runtime

import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceCapabilities
import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceContext
import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceKind
import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceResult
import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceStatus
import io.github.beyondwin.fixthis.compose.core.model.FixThisRect
import io.github.beyondwin.fixthis.mcp.session.bridge.RuntimeEvidenceBridge
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDto
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationTargetDto
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.dto.SessionStatusDto
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotDto
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionException
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionStore
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.RUNTIME_EVIDENCE_CONTEXT_CHANGED_PREFIX
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.channels.ClosedByInterruptException
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RuntimeEvidenceCaptureCoordinatorTest {
    @Test
    fun baselineLinksOneSharedCaptureToTwoItemsOnlyAfterBundleCommit() = runBlocking {
        val fixture = fixture(itemCount = 2)

        val actual = fixture.coordinator.collect(fixture.request(itemIds = listOf("i1", "i2")))

        assertEquals(RuntimeEvidenceStatus.COMPLETE, actual.status)
        assertEquals(listOf("i1", "i2"), actual.linkedItemIds)
        assertEquals(3, actual.attachmentIds.size)
        assertEquals(1, fixture.artifacts.commits.size)
        assertEquals(setOf(actual.captureId), fixture.store.getSession("s1").runtimeEvidence.map { it.captureId }.toSet())
        assertTrue(fixture.store.getSession("s1").items.all { it.runtimeEvidenceIds == actual.attachmentIds })
    }

    @Test
    fun processWideCollectorConcurrencyNeverExceedsTwoAcrossCoordinatorInstances() = runBlocking {
        val active = AtomicInteger()
        val maximum = AtomicInteger()
        val bridge = FakeRuntimeEvidenceBridge(
            timing = FakeBridgeTiming(collectDelayMillis = 40),
            coordination = FakeBridgeCoordination(active = active, maximum = maximum),
        )
        val first = fixture(bridge = bridge, sessionId = "s-process-a")
        val second = fixture(bridge = bridge, sessionId = "s-process-b")

        awaitAll(
            async { first.coordinator.collect(first.request()) },
            async { second.coordinator.collect(second.request()) },
        )

        assertTrue(maximum.get() <= 2, "observed collector concurrency ${maximum.get()}")
    }

    @Test
    fun deadlineReturnsTimeoutWithoutLinkingWhenNoCollectorCompletes() = runBlocking {
        val fixture = fixture(
            bridge = FakeRuntimeEvidenceBridge(timing = FakeBridgeTiming(collectDelayMillis = 200)),
            timing = FixtureTiming(deadlineMillis = 30),
        )

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceStatus.FAILED, actual.status)
        assertEquals(RuntimeEvidenceFailureReason.CAPTURE_TIMEOUT, actual.failureReason)
        assertTrue(actual.linkedItemIds.isEmpty())
        assertTrue(fixture.store.getSession("s1").runtimeEvidence.isEmpty())
    }

    @Test
    fun deadlineKeepsFastArtifactSynthesizesSlowTimeoutsAndReleasesPermits() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            timing = FakeBridgeTiming(
                delayByKind = mapOf(
                    CliRuntimeEvidenceKind.MEMORY_SUMMARY to 1_000,
                    CliRuntimeEvidenceKind.FRAME_SUMMARY to 1_000,
                ),
            ),
        )
        val fixture = fixture(bridge = bridge, timing = FixtureTiming(deadlineMillis = 300))

        val timed = fixture.coordinator.collect(fixture.request())
        val immediate = fixture.coordinator.collect(fixture.request(preset = RuntimeEvidencePreset.LOGS))

        assertEquals(RuntimeEvidenceStatus.PARTIAL, timed.status, timed.toString())
        assertEquals(setOf(RuntimeEvidenceType.LOGCAT_WINDOW), fixture.artifacts.commits.first().inputs.map { it.type }.toSet())
        val stored = fixture.store.getSession("s1").runtimeEvidence.filter { it.captureId == timed.captureId }
        assertEquals(RuntimeEvidenceStatus.COMPLETE, stored.single { it.type == RuntimeEvidenceType.LOGCAT_WINDOW }.status)
        assertEquals(
            2,
            stored.count {
                it.status == RuntimeEvidenceStatus.FAILED &&
                    it.failureReason == RuntimeEvidenceFailureReason.CAPTURE_TIMEOUT
            },
        )
        assertEquals(RuntimeEvidenceStatus.COMPLETE, immediate.status)
    }

    @Test
    fun automaticCallsDeduplicateInFlightAndEntryIsRemovedAfterCompletion() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            timing = FakeBridgeTiming(collectDelayMillis = 30),
            coordination = FakeBridgeCoordination(startContextBarrier = SuspendBarrier(2)),
        )
        val fixture = fixture(bridge = bridge)
        val request = fixture.request(trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO)

        val results = awaitAll(
            async { fixture.coordinator.collect(request) },
            async { fixture.coordinator.collect(request) },
        )
        val third = fixture.coordinator.collect(request)

        assertEquals(results[0].captureId, results[1].captureId)
        assertNotEquals(results[0].captureId, third.captureId)
        assertEquals(6, bridge.collectCalls.get())
    }

    @Test
    fun automaticDisjointItemBatchesShareCaptureAndLinkEveryCaller() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            timing = FakeBridgeTiming(collectDelayMillis = 30),
            coordination = FakeBridgeCoordination(startContextBarrier = SuspendBarrier(2)),
        )
        val fixture = fixture(bridge = bridge, itemCount = 2)

        val results = awaitAll(
            async {
                fixture.coordinator.collect(
                    fixture.request(itemIds = listOf("i1"), trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO),
                )
            },
            async {
                fixture.coordinator.collect(
                    fixture.request(itemIds = listOf("i2"), trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO),
                )
            },
        )

        assertEquals(3, bridge.collectCalls.get())
        assertEquals(1, fixture.artifacts.commits.size)
        assertEquals(results[0].captureId, results[1].captureId)
        assertEquals(results[0].attachmentIds, results[1].attachmentIds)
        val stored = fixture.store.getSession("s1")
        assertEquals(results[0].attachmentIds, stored.items.single { it.itemId == "i1" }.runtimeEvidenceIds)
        assertEquals(results[0].attachmentIds, stored.items.single { it.itemId == "i2" }.runtimeEvidenceIds)
    }
}

class RuntimeEvidenceCaptureContextTest {

    @Test
    fun endContextUsesTheRemainingOverallDeadlineBeyondTheFormerReserve() = runBlocking {
        val fixture = fixture(
            bridge = FakeRuntimeEvidenceBridge(timing = FakeBridgeTiming(contextDelayMillis = 600)),
            timing = FixtureTiming(deadlineMillis = 1_600),
        )
        val started = System.nanoTime()

        val actual = fixture.coordinator.collect(fixture.request())
        val elapsedMillis = (System.nanoTime() - started) / 1_000_000

        assertEquals(RuntimeEvidenceStatus.COMPLETE, actual.status, actual.toString())
        assertTrue(elapsedMillis in 1_100..1_599, "capture did not respect remaining total deadline: $elapsedMillis ms")
    }

    @Test
    fun slowContextChecksKeepTheEvidenceCollectedBeforeTheDeadline() = runBlocking {
        val fixture = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                timing = FakeBridgeTiming(
                    contextDelayMillis = 600,
                    delayByKind = mapOf(CliRuntimeEvidenceKind.MEMORY_SUMMARY to 5_000),
                ),
            ),
        )

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceStatus.PARTIAL, actual.status, actual.toString())
        assertEquals(
            setOf(RuntimeEvidenceType.LOGCAT_WINDOW, RuntimeEvidenceType.FRAME_SUMMARY),
            fixture.artifacts.commits.single().inputs.map { it.type }.toSet(),
        )
    }

    @Test
    fun endContextStillTimesOutWhenTheRemainingOverallDeadlineExpires() = runBlocking {
        val fixture = fixture(
            bridge = FakeRuntimeEvidenceBridge(timing = FakeBridgeTiming(contextDelayMillis = 600)),
            timing = FixtureTiming(deadlineMillis = 900),
        )
        val started = System.nanoTime()

        val actual = fixture.coordinator.collect(fixture.request())
        val elapsedMillis = (System.nanoTime() - started) / 1_000_000

        assertEquals(RuntimeEvidenceStatus.FAILED, actual.status)
        assertEquals(RuntimeEvidenceFailureReason.CAPTURE_TIMEOUT, actual.failureReason)
        assertTrue(elapsedMillis < 1_100, "capture exceeded total deadline: $elapsedMillis ms")
    }

    @Test
    fun startContextCapabilitiesCollectorsAndEndContextShareOneWallClockDeadline() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            timing = FakeBridgeTiming(
                contextDelayMillis = 20,
                capabilitiesDelayMillis = 20,
                collectDelayMillis = 200,
            ),
        )
        val fixture = fixture(bridge = bridge, timing = FixtureTiming(deadlineMillis = 90))
        val started = System.nanoTime()

        val actual = fixture.coordinator.collect(fixture.request())
        val elapsedMillis = (System.nanoTime() - started) / 1_000_000

        assertTrue(elapsedMillis < 180, "capture exceeded total budget: $elapsedMillis ms")
        assertEquals(RuntimeEvidenceStatus.FAILED, actual.status)
        assertTrue(
            actual.failureReason in setOf(
                RuntimeEvidenceFailureReason.CAPTURE_TIMEOUT,
                RuntimeEvidenceFailureReason.DEVICE_UNAVAILABLE,
            ),
        )
    }

    @Test
    fun cancellingFirstAutomaticWaiterDoesNotCancelSharedCapture() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(timing = FakeBridgeTiming(collectDelayMillis = 50))
        val fixture = fixture(bridge = bridge)
        val request = fixture.request(trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO)
        val first = async { fixture.coordinator.collect(request) }
        delay(10)
        val second = async { fixture.coordinator.collect(request) }

        first.cancel(CancellationException("caller left"))
        first.cancelAndJoin()
        val actual = second.await()

        assertEquals(RuntimeEvidenceStatus.COMPLETE, actual.status)
        assertEquals(3, bridge.collectCalls.get())
    }

    @Test
    fun serialAndInstallChangesFailWithoutLinkingAndDeleteUnlinkedBundle() = runBlocking {
        val serial = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                contexts = listOf(context(), context().copy(deviceSerial = "other")),
            ),
        )
        val install = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                contexts = listOf(context(), context().copy(installEpochMillis = 99)),
            ),
            sessionId = "s-install",
        )

        val serialResult = serial.coordinator.collect(serial.request())
        val installResult = install.coordinator.collect(install.request())

        listOf(serialResult, installResult).forEach {
            assertEquals(RuntimeEvidenceStatus.FAILED, it.status)
            assertEquals(RuntimeEvidenceFailureReason.CONTEXT_CHANGED, it.failureReason)
            assertTrue(it.linkedItemIds.isEmpty())
        }
        assertTrue(serial.artifacts.commits.isEmpty())
        assertTrue(install.artifacts.commits.isEmpty())
        assertTrue(serial.artifacts.deletes.isEmpty())
        assertTrue(install.artifacts.deletes.isEmpty())
    }

    @Test
    fun unreadInstallTimeIsNotAChangeWhileTheProcessIsTheSame() = runBlocking {
        val unread = context().copy(installEpochMillis = null)
        listOf(listOf(context(), unread), listOf(unread, context())).forEachIndexed { index, contexts ->
            val fixture = fixture(bridge = FakeRuntimeEvidenceBridge(contexts = contexts), sessionId = "s-unread-$index")

            val actual = fixture.coordinator.collect(fixture.request())

            assertEquals(RuntimeEvidenceStatus.COMPLETE, actual.status, actual.toString())
        }
    }

    @Test
    fun unreadInstallTimeStillFailsWhenTheProcessChangedOrIsUnknown() = runBlocking {
        listOf(202, null).forEachIndexed { index, pid ->
            val fixture = fixture(
                bridge = FakeRuntimeEvidenceBridge(
                    contexts = listOf(context(), context().copy(installEpochMillis = null, pid = pid)),
                ),
                sessionId = "s-unread-restart-$index",
            )

            val actual = fixture.coordinator.collect(fixture.request())

            assertEquals(RuntimeEvidenceFailureReason.CONTEXT_CHANGED, actual.failureReason)
        }
    }

    @Test
    fun emptyUnsupportedOutputStillRunsEndContextAndRejectsSerialDrift() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            contexts = listOf(context(), context().copy(deviceSerial = "other")),
            results = mapOf(
                CliRuntimeEvidenceKind.LOGCAT_WINDOW to result(
                    CliRuntimeEvidenceKind.LOGCAT_WINDOW,
                    CliRuntimeEvidenceStatus.UNSUPPORTED,
                    "",
                    failureCode = "unsupported",
                ),
            ),
        )
        val fixture = fixture(bridge = bridge)

        val actual = fixture.coordinator.collect(fixture.request(preset = RuntimeEvidencePreset.LOGS))

        assertEquals(RuntimeEvidenceStatus.FAILED, actual.status)
        assertEquals(RuntimeEvidenceFailureReason.CONTEXT_CHANGED, actual.failureReason)
        assertTrue(fixture.store.getSession("s1").runtimeEvidence.isEmpty())
    }

    @Test
    fun pidRestartKeepsUsefulEvidenceAsPartial() = runBlocking {
        val fixture = fixture(
            bridge = FakeRuntimeEvidenceBridge(contexts = listOf(context(), context().copy(pid = 202))),
        )

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceStatus.PARTIAL, actual.status)
        assertTrue(RuntimeEvidenceWarning.PROCESS_RESTARTED in actual.warnings)
        assertEquals(3, actual.attachmentIds.size)
    }

    @Test
    fun missingStartPidStillCollectsCrashLogsAndMarksMemoryAndFramesNotRunning() = runBlocking {
        val fixture = fixture(
            bridge = FakeRuntimeEvidenceBridge(contexts = listOf(context().copy(pid = null), context().copy(pid = null))),
        )

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceStatus.PARTIAL, actual.status)
        assertEquals(1, (fixture.coordinatorBridge as? FakeRuntimeEvidenceBridge)?.collectCalls?.get())
        assertEquals(
            2,
            fixture.store.getSession("s1").runtimeEvidence.count {
                it.failureReason == RuntimeEvidenceFailureReason.PROCESS_NOT_RUNNING
            },
        )
    }

    @Test
    fun fingerprintDriftLowersTrustWithoutInvalidatingCapture() = runBlocking {
        val fixture = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                contexts = listOf(context(), context().copy(currentScreenFingerprint = "new-screen")),
            ),
            timing = FixtureTiming(clockValues = listOf(3_000, 3_100)),
        )

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceStatus.PARTIAL, actual.status)
        assertTrue(RuntimeEvidenceWarning.CONTEXT_CHANGED in actual.warnings)
        assertTrue(fixture.store.getSession("s1").runtimeEvidence.all { it.proximity != RuntimeEvidenceProximity.NEAR })
    }

    @Test
    fun unavailableFingerprintEnrichmentDoesNotInventContextDrift() = runBlocking {
        val fixture = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                contexts = listOf(
                    context().copy(currentScreenFingerprint = null),
                    context(),
                ),
            ),
        )

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceStatus.COMPLETE, actual.status)
        assertFalse(RuntimeEvidenceWarning.CONTEXT_CHANGED in actual.warnings)
    }

    @Test
    fun unavailableStartFingerprintStillDetectsPersistedToEndDrift() = runBlocking {
        val fixture = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                contexts = listOf(
                    context().copy(currentScreenFingerprint = null),
                    context().copy(currentScreenFingerprint = "different-screen"),
                ),
            ),
        )

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceStatus.PARTIAL, actual.status)
        assertTrue(RuntimeEvidenceWarning.CONTEXT_CHANGED in actual.warnings)
        assertTrue(fixture.store.getSession("s1").runtimeEvidence.all { it.proximity != RuntimeEvidenceProximity.NEAR })
    }

    @Test
    fun proximityUsesInclusiveThreeAndFifteenSecondBoundaries() = runBlocking {
        val near = fixture(timing = FixtureTiming(clockValues = listOf(4_000, 4_100)), sessionId = "near")
        val delayed = fixture(timing = FixtureTiming(clockValues = listOf(16_000, 16_100)), sessionId = "delayed")
        val stale = fixture(timing = FixtureTiming(clockValues = listOf(16_001, 16_101)), sessionId = "stale")

        near.coordinator.collect(near.request())
        delayed.coordinator.collect(delayed.request())
        stale.coordinator.collect(stale.request())

        assertEquals(RuntimeEvidenceProximity.NEAR, near.store.getSession("near").runtimeEvidence.first().proximity)
        assertEquals(RuntimeEvidenceProximity.DELAYED, delayed.store.getSession("delayed").runtimeEvidence.first().proximity)
        assertEquals(RuntimeEvidenceProximity.STALE, stale.store.getSession("stale").runtimeEvidence.first().proximity)
        assertTrue(stale.store.getSession("stale").runtimeEvidence.all { RuntimeEvidenceWarning.STALE_WINDOW in it.warnings })
    }

    @Test
    fun negativeCaptureDeltaIsNeverClassifiedNear() = runBlocking {
        val fixture = fixture(timing = FixtureTiming(clockValues = listOf(999, 1_100)))

        fixture.coordinator.collect(fixture.request())

        assertTrue(
            fixture.store.getSession("s1").runtimeEvidence.all {
                it.proximity == RuntimeEvidenceProximity.STALE && RuntimeEvidenceWarning.CONTEXT_CHANGED in it.warnings
            },
        )
    }

    @Test
    fun missingScreenClosedSessionAndDeletedItemFailWithoutLinks() = runBlocking {
        val missingScreen = fixture()
        val closed = fixture(sessionId = "closed")
        closed.store.replaceSessionForDomain(closed.store.getSession("closed").copy(status = SessionStatusDto.CLOSED))
        val deleteBridge = FakeRuntimeEvidenceBridge()
        val deleted = fixture(bridge = deleteBridge, sessionId = "deleted")
        deleteBridge.afterFirstCollect = { deleted.store.deleteDraftItem("deleted", "i1") }

        val missingResult = missingScreen.coordinator.collect(missingScreen.request(screenId = "unknown"))
        val closedResult = closed.coordinator.collect(closed.request())
        val deletedResult = deleted.coordinator.collect(deleted.request())

        listOf(missingResult, closedResult, deletedResult).forEach {
            assertEquals(RuntimeEvidenceStatus.FAILED, it.status)
            assertEquals(RuntimeEvidenceFailureReason.CONTEXT_CHANGED, it.failureReason)
            assertTrue(it.linkedItemIds.isEmpty())
        }
        assertTrue(deleted.artifacts.commits.isEmpty())
        assertTrue(deleted.artifacts.deletes.isEmpty())
    }

    @Test
    fun unsupportedPermissionTruncationAndRedactionRemainExplicit() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            results = mapOf(
                CliRuntimeEvidenceKind.LOGCAT_WINDOW to result(
                    CliRuntimeEvidenceKind.LOGCAT_WINDOW,
                    CliRuntimeEvidenceStatus.PARTIAL,
                    "api_key=raw-secret java.lang.IllegalStateException",
                    warnings = setOf("output_truncated"),
                    failureCode = "permission_denied",
                ),
                CliRuntimeEvidenceKind.MEMORY_SUMMARY to result(
                    CliRuntimeEvidenceKind.MEMORY_SUMMARY,
                    CliRuntimeEvidenceStatus.UNSUPPORTED,
                    "",
                    failureCode = "unsupported",
                ),
                CliRuntimeEvidenceKind.FRAME_SUMMARY to result(
                    CliRuntimeEvidenceKind.FRAME_SUMMARY,
                    CliRuntimeEvidenceStatus.COMPLETE,
                    "Janky frames: 2",
                ),
            ),
        )
        val fixture = fixture(bridge = bridge)

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceStatus.PARTIAL, actual.status)
        assertTrue(RuntimeEvidenceWarning.OUTPUT_TRUNCATED in actual.warnings)
        assertTrue(RuntimeEvidenceWarning.REDACTION_APPLIED in actual.warnings)
        assertFalse(fixture.artifacts.commits.flatMap { it.inputs }.any { it.redactedText.contains("raw-secret") })
        assertFalse(fixture.store.getSession("s1").runtimeEvidence.any { it.summary.contains("raw-secret") })
    }

    @Test
    fun persistedCommandMetadataUsesFixedIdentityInsteadOfRawArguments() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            results = defaultResults().mapValues { (_, value) ->
                value.copy(command = listOf("/Users/dev/Android/sdk/adb", "shell", "api_key=raw-secret"))
            },
        )
        val fixture = fixture(bridge = bridge)

        fixture.coordinator.collect(fixture.request())

        fixture.store.getSession("s1").runtimeEvidence.forEach { attachment ->
            assertTrue(attachment.captureCommand.orEmpty().startsWith("adb:"))
            assertFalse(attachment.captureCommand.orEmpty().contains("/Users"))
            assertFalse(attachment.captureCommand.orEmpty().contains("raw-secret"))
        }
    }

    @Test
    fun quotaAndWriteFailuresReturnStableFailureWithoutEventLinks() = runBlocking {
        val quota = fixture(effects = FixtureEffects(artifactFailure = RuntimeEvidenceArtifactQuotaException("full")))
        val write = fixture(effects = FixtureEffects(artifactFailure = IllegalStateException("disk")), sessionId = "write")

        val quotaResult = quota.coordinator.collect(quota.request())
        val writeResult = write.coordinator.collect(write.request())

        assertEquals(RuntimeEvidenceFailureReason.QUOTA_EXCEEDED, quotaResult.failureReason)
        assertEquals(RuntimeEvidenceFailureReason.ARTIFACT_WRITE_FAILED, writeResult.failureReason)
        assertTrue(quota.store.getSession("s1").runtimeEvidence.isEmpty())
        assertTrue(write.store.getSession("write").runtimeEvidence.isEmpty())
    }

    @Test
    fun onlyTransientFailuresRetryOnce() = runBlocking {
        val transient = FakeRuntimeEvidenceBridge(
            scriptedResults = ArrayDeque(
                listOf(
                    result(
                        CliRuntimeEvidenceKind.LOGCAT_WINDOW,
                        CliRuntimeEvidenceStatus.FAILED,
                        "",
                        failureCode = "adb_command_failed",
                    ),
                    result(CliRuntimeEvidenceKind.LOGCAT_WINDOW, CliRuntimeEvidenceStatus.COMPLETE, "ok"),
                ),
            ),
        )
        val permission = FakeRuntimeEvidenceBridge(
            results = mapOf(
                CliRuntimeEvidenceKind.LOGCAT_WINDOW to result(
                    CliRuntimeEvidenceKind.LOGCAT_WINDOW,
                    CliRuntimeEvidenceStatus.FAILED,
                    "",
                    failureCode = "permission_denied",
                ),
            ),
        )
        val transientFixture = fixture(bridge = transient)
        val permissionFixture = fixture(bridge = permission, sessionId = "permission")

        transientFixture.coordinator.collect(transientFixture.request(preset = RuntimeEvidencePreset.LOGS))
        permissionFixture.coordinator.collect(permissionFixture.request(preset = RuntimeEvidencePreset.LOGS))

        assertEquals(2, transient.collectCalls.get())
        assertEquals(1, permission.collectCalls.get())
    }

    @Test
    fun mixedFailedAndUnsupportedCollectorsWithoutArtifactsReportFailed() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            results = mapOf(
                CliRuntimeEvidenceKind.LOGCAT_WINDOW to result(
                    CliRuntimeEvidenceKind.LOGCAT_WINDOW,
                    CliRuntimeEvidenceStatus.FAILED,
                    "",
                    failureCode = "permission_denied",
                ),
                CliRuntimeEvidenceKind.MEMORY_SUMMARY to result(
                    CliRuntimeEvidenceKind.MEMORY_SUMMARY,
                    CliRuntimeEvidenceStatus.UNSUPPORTED,
                    "",
                    failureCode = "unsupported",
                ),
                CliRuntimeEvidenceKind.FRAME_SUMMARY to result(
                    CliRuntimeEvidenceKind.FRAME_SUMMARY,
                    CliRuntimeEvidenceStatus.UNSUPPORTED,
                    "",
                    failureCode = "unsupported",
                ),
            ),
        )
        val fixture = fixture(bridge = bridge)

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceStatus.FAILED, actual.status)
        assertEquals(RuntimeEvidenceFailureReason.PERMISSION_DENIED, actual.failureReason)
        assertTrue(actual.attachmentIds.isEmpty())
        assertTrue(fixture.store.getSession("s1").runtimeEvidence.isEmpty())
    }
}

class RuntimeEvidenceCaptureHardeningTest {

    @Test
    fun artifactCommitAndLinkingRespectTheEndToEndDeadline() = runBlocking {
        val blockedCommit = fixture(
            timing = FixtureTiming(deadlineMillis = 250),
            effects = FixtureEffects(artifactDelayMillis = 5_000),
        )
        val blockedLink = fixture(
            sessionId = "blocked-link",
            timing = FixtureTiming(deadlineMillis = 100),
            effects = FixtureEffects(
                linker = { _, _, _, _, _ ->
                    Thread.sleep(5_000)
                    error("late link must not complete")
                },
            ),
        )

        val startedAt = System.nanoTime()
        val commitResult = blockedCommit.coordinator.collect(blockedCommit.request())
        val linkResult = blockedLink.coordinator.collect(blockedLink.request())
        val elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000

        assertEquals(RuntimeEvidenceFailureReason.CAPTURE_TIMEOUT, commitResult.failureReason)
        assertEquals(RuntimeEvidenceFailureReason.CAPTURE_TIMEOUT, linkResult.failureReason)
        assertTrue(elapsedMillis < 1_000, "deadline took ${elapsedMillis}ms")
        assertTrue(blockedCommit.store.getSession("s1").runtimeEvidence.isEmpty())
        assertTrue(blockedLink.store.getSession("blocked-link").runtimeEvidence.isEmpty())
    }

    @Test
    fun linkWriteInterruptedByTheDeadlineReportsTimeout() = runBlocking {
        val fixture = fixture(
            timing = FixtureTiming(deadlineMillis = 250),
            effects = FixtureEffects(
                linker = { _, _, _, _, _ ->
                    try {
                        Thread.sleep(5_000)
                    } catch (_: InterruptedException) {
                        throw UncheckedIOException(ClosedByInterruptException())
                    }
                    error("late link must not complete")
                },
            ),
        )

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceFailureReason.CAPTURE_TIMEOUT, actual.failureReason)
        assertTrue(fixture.artifacts.deletes.isEmpty())
    }

    @Test
    fun linkTimeoutPreservesBundleWhenMutationCommittedBeforeDeadline() = runBlocking {
        lateinit var linkedStore: FeedbackSessionStore
        val fixture = fixture(
            sessionId = "committed-before-timeout",
            timing = FixtureTiming(deadlineMillis = 100),
            effects = FixtureEffects(
                linker = { sessionId, screenId, itemIds, attachments, status ->
                    val linked = linkedStore.attachRuntimeEvidence(sessionId, screenId, itemIds, attachments, status)
                    Thread.sleep(5_000)
                    linked
                },
            ),
        )
        linkedStore = fixture.store

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceFailureReason.CAPTURE_TIMEOUT, actual.failureReason)
        assertTrue(fixture.store.getSession(fixture.sessionId).runtimeEvidence.isNotEmpty())
        assertTrue(fixture.artifacts.deletes.isEmpty())
    }

    @Test
    fun thrownCollectorRuntimeAndIoFailuresBecomeTypedResultsWithOneRetry() = runBlocking {
        val runtime = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                failures = FakeBridgeFailures(
                    collectFailures = ArrayDeque(
                        listOf(IllegalStateException("adb exploded"), IllegalStateException("adb exploded again")),
                    ),
                ),
            ),
        )
        val io = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                failures = FakeBridgeFailures(
                    collectFailures = ArrayDeque(listOf(IOException("device gone"), IOException("still gone"))),
                ),
            ),
            sessionId = "io",
        )

        val runtimeResult = runtime.coordinator.collect(runtime.request(preset = RuntimeEvidencePreset.LOGS))
        val ioResult = io.coordinator.collect(io.request(preset = RuntimeEvidencePreset.LOGS))

        assertEquals(RuntimeEvidenceFailureReason.DEVICE_UNAVAILABLE, runtimeResult.failureReason)
        assertEquals(RuntimeEvidenceFailureReason.DEVICE_UNAVAILABLE, ioResult.failureReason)
        assertEquals(2, (runtime.coordinatorBridge as FakeRuntimeEvidenceBridge).collectCalls.get())
        assertEquals(2, (io.coordinatorBridge as FakeRuntimeEvidenceBridge).collectCalls.get())
    }

    @Test
    fun thrownCollectorFailureRetriesAndUsesSecondSuccessfulResult() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            failures = FakeBridgeFailures(
                collectFailures = ArrayDeque(listOf(IOException("first adb call failed"))),
            ),
        )
        val fixture = fixture(bridge = bridge)

        val actual = fixture.coordinator.collect(fixture.request(preset = RuntimeEvidencePreset.LOGS))

        assertEquals(RuntimeEvidenceStatus.COMPLETE, actual.status)
        assertEquals(2, bridge.collectCalls.get())
        assertEquals(1, fixture.artifacts.commits.size)
    }

    @Test
    fun startCapabilitiesAndEndExceptionsNormalizeWithoutEscaping() = runBlocking {
        val startRuntime = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                failures = FakeBridgeFailures(contextFailures = mapOf(1 to IllegalStateException("start"))),
            ),
        )
        val startIo = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                failures = FakeBridgeFailures(contextFailures = mapOf(1 to IOException("start io"))),
            ),
            sessionId = "start-io",
        )
        val capabilities = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                failures = FakeBridgeFailures(capabilitiesFailure = IOException("capabilities")),
            ),
            sessionId = "capabilities",
        )
        val end = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                failures = FakeBridgeFailures(
                    contextFailures = mapOf(2 to IOException("end")),
                ),
            ),
            sessionId = "end",
        )

        val startRuntimeResult = startRuntime.coordinator.collect(startRuntime.request())
        val startIoResult = startIo.coordinator.collect(startIo.request())
        val capabilitiesResult = capabilities.coordinator.collect(capabilities.request())
        val endResult = end.coordinator.collect(end.request())

        assertEquals(RuntimeEvidenceFailureReason.DEVICE_UNAVAILABLE, startRuntimeResult.failureReason)
        assertEquals(RuntimeEvidenceFailureReason.DEVICE_UNAVAILABLE, startIoResult.failureReason)
        assertEquals(RuntimeEvidenceStatus.UNSUPPORTED, capabilitiesResult.status)
        assertEquals(RuntimeEvidenceFailureReason.DEVICE_UNAVAILABLE, endResult.failureReason)
    }

    @Test
    fun externalCollectorCancellationStillPropagates() {
        val fixture = fixture(
            bridge = FakeRuntimeEvidenceBridge(
                failures = FakeBridgeFailures(
                    collectFailures = ArrayDeque(listOf(CancellationException("caller cancelled"))),
                ),
            ),
        )

        assertFailsWith<CancellationException> {
            runBlocking { fixture.coordinator.collect(fixture.request(preset = RuntimeEvidencePreset.LOGS)) }
        }
    }

    @Test
    fun genericLinkWriterFailureKeepsCommittedBundleForReplayButContextRejectionDeletesIt() = runBlocking {
        // The concrete store's event-before-snapshot behavior is covered by RuntimeEvidenceSessionEventTest.
        // This assertion pins the coordinator boundary through a deliberately failing link port.
        val fixture = fixture(
            effects = FixtureEffects(
                linker = { _, _, _, _, _ -> throw IllegalStateException("snapshot failed after event") },
            ),
        )

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceStatus.FAILED, actual.status)
        assertTrue(fixture.artifacts.deletes.isEmpty())
        assertTrue(fixture.artifacts.commits.isNotEmpty())
        assertNull(actual.skippedReason)
    }

    @Test
    fun exactPreAppendContextRejectionDeletesCommittedBundleExactlyOnce() = runBlocking {
        val fixture = fixture(
            effects = FixtureEffects(
                linker = { _, _, _, _, _ ->
                    throw FeedbackSessionException("${RUNTIME_EVIDENCE_CONTEXT_CHANGED_PREFIX}: item deleted")
                },
            ),
        )

        val actual = fixture.coordinator.collect(fixture.request())

        assertEquals(RuntimeEvidenceFailureReason.CONTEXT_CHANGED, actual.failureReason)
        assertEquals(listOf("s1" to actual.captureId), fixture.artifacts.deletes)
    }

    @Test
    fun automaticContextRejectionDoesNotDeleteBundleLinkedByAnotherCaller() = runBlocking {
        lateinit var linkedStore: FeedbackSessionStore
        val bridge = FakeRuntimeEvidenceBridge(
            timing = FakeBridgeTiming(collectDelayMillis = 30),
            coordination = FakeBridgeCoordination(startContextBarrier = SuspendBarrier(2)),
        )
        val fixture = fixture(
            bridge = bridge,
            itemCount = 2,
            effects = FixtureEffects(
                linker = { sessionId, screenId, itemIds, attachments, status ->
                    if ("i1" in itemIds) {
                        throw FeedbackSessionException("${RUNTIME_EVIDENCE_CONTEXT_CHANGED_PREFIX}: i1 deleted")
                    }
                    linkedStore.attachRuntimeEvidence(sessionId, screenId, itemIds, attachments, status)
                },
            ),
        )
        linkedStore = fixture.store

        val results = awaitAll(
            async {
                fixture.coordinator.collect(
                    fixture.request(itemIds = listOf("i1"), trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO),
                )
            },
            async {
                fixture.coordinator.collect(
                    fixture.request(itemIds = listOf("i2"), trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO),
                )
            },
        )

        assertEquals(
            RuntimeEvidenceFailureReason.CONTEXT_CHANGED,
            results.single { it.failureReason == RuntimeEvidenceFailureReason.CONTEXT_CHANGED }.failureReason,
        )
        assertEquals(RuntimeEvidenceStatus.COMPLETE, results.single { "i2" in it.linkedItemIds }.status)
        assertTrue(fixture.artifacts.deletes.isEmpty())
        assertEquals(1, fixture.artifacts.commits.size)
    }

    @Test
    fun automaticGenericLinkFailurePreventsDeletionWhenAnotherCallerIsExactlyRejected() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            timing = FakeBridgeTiming(collectDelayMillis = 30),
            coordination = FakeBridgeCoordination(startContextBarrier = SuspendBarrier(2)),
        )
        val fixture = fixture(
            bridge = bridge,
            itemCount = 2,
            effects = FixtureEffects(
                linker = { _, _, itemIds, _, _ ->
                    if ("i1" in itemIds) error("snapshot may have failed after event append")
                    throw FeedbackSessionException("${RUNTIME_EVIDENCE_CONTEXT_CHANGED_PREFIX}: i2 deleted")
                },
            ),
        )

        val results = awaitAll(
            async {
                fixture.coordinator.collect(
                    fixture.request(itemIds = listOf("i1"), trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO),
                )
            },
            async {
                fixture.coordinator.collect(
                    fixture.request(itemIds = listOf("i2"), trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO),
                )
            },
        )

        assertTrue(results.all { it.status == RuntimeEvidenceStatus.FAILED })
        assertTrue(fixture.artifacts.deletes.isEmpty())
        assertEquals(1, fixture.artifacts.commits.size)
    }

    @Test
    fun automaticAllExactRejectionsDeleteSharedBundleExactlyOnce() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            timing = FakeBridgeTiming(collectDelayMillis = 30),
            coordination = FakeBridgeCoordination(startContextBarrier = SuspendBarrier(2)),
        )
        val fixture = fixture(
            bridge = bridge,
            itemCount = 2,
            effects = FixtureEffects(
                linker = { _, _, _, _, _ ->
                    throw FeedbackSessionException("${RUNTIME_EVIDENCE_CONTEXT_CHANGED_PREFIX}: deleted")
                },
            ),
        )

        val results = awaitAll(
            async {
                fixture.coordinator.collect(
                    fixture.request(itemIds = listOf("i1"), trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO),
                )
            },
            async {
                fixture.coordinator.collect(
                    fixture.request(itemIds = listOf("i2"), trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO),
                )
            },
        )

        assertTrue(results.all { it.failureReason == RuntimeEvidenceFailureReason.CONTEXT_CHANGED })
        assertEquals(1, fixture.artifacts.deletes.size)
        assertEquals(1, fixture.artifacts.commits.size)
    }

    @Test
    fun cancelledAutomaticLeasePreventsDeletionAfterOtherCallerExactRejection() = runBlocking {
        val bridge = FakeRuntimeEvidenceBridge(
            timing = FakeBridgeTiming(collectDelayMillis = 50),
            coordination = FakeBridgeCoordination(startContextBarrier = SuspendBarrier(2)),
        )
        val fixture = fixture(
            bridge = bridge,
            effects = FixtureEffects(
                linker = { _, _, _, _, _ ->
                    throw FeedbackSessionException("${RUNTIME_EVIDENCE_CONTEXT_CHANGED_PREFIX}: deleted")
                },
            ),
        )
        val request = fixture.request(trigger = RuntimeEvidenceTrigger.HANDOFF_AUTO)
        val cancelled = async { fixture.coordinator.collect(request) }
        val rejected = async { fixture.coordinator.collect(request) }
        delay(10)

        cancelled.cancel(CancellationException("caller left"))
        cancelled.cancelAndJoin()
        val rejectedResult = rejected.await()

        assertEquals(RuntimeEvidenceFailureReason.CONTEXT_CHANGED, rejectedResult.failureReason)
        assertTrue(fixture.artifacts.deletes.isEmpty())
        assertEquals(1, fixture.artifacts.commits.size)
    }
}

private fun fixture(
    bridge: FakeRuntimeEvidenceBridge = FakeRuntimeEvidenceBridge(),
    itemCount: Int = 1,
    sessionId: String = "s1",
    timing: FixtureTiming = FixtureTiming(),
    effects: FixtureEffects = FixtureEffects(),
): Fixture {
    val deadlineMillis = timing.deadlineMillis
    val clockValues = timing.clockValues
    val clock = ArrayDeque(clockValues)
    val store = FeedbackSessionStore(clock = { clockValues.last() }, idGenerator = AtomicIds()::next)
    store.replaceSessionForDomain(session(sessionId, itemCount))
    val artifacts = RecordingArtifactStore(effects.artifactFailure, effects.artifactDelayMillis)
    val coordinator = RuntimeEvidenceCaptureCoordinator(
        bridge = bridge,
        store = store,
        projectRoot = java.io.File("/tmp/$sessionId"),
        artifactStore = artifacts,
        dependencies = RuntimeEvidenceCaptureDependencies(
            redactor = RuntimeEvidenceRedactor(),
            summarizer = RuntimeEvidenceSummarizer(RuntimeEvidenceRedactor()),
            idGenerator = AtomicIds("capture")::next,
            clock = { if (clock.isEmpty()) clockValues.last() else clock.removeFirst() },
            deadlineMillis = deadlineMillis,
            linker = effects.linker,
        ),
    )
    return Fixture(store, artifacts, coordinator, sessionId, bridge)
}

private data class Fixture(
    val store: FeedbackSessionStore,
    val artifacts: RecordingArtifactStore,
    val coordinator: RuntimeEvidenceCaptureCoordinator,
    val sessionId: String,
    val coordinatorBridge: RuntimeEvidenceBridge,
) {
    fun request(
        itemIds: List<String> = listOf("i1"),
        screenId: String = "screen1",
        preset: RuntimeEvidencePreset = RuntimeEvidencePreset.BASELINE,
        trigger: RuntimeEvidenceTrigger = RuntimeEvidenceTrigger.MCP_MANUAL,
    ) = RuntimeEvidenceCaptureRequest(sessionId, itemIds, screenId, preset, trigger)
}

private data class FixtureTiming(
    val deadlineMillis: Long = 2_500,
    val clockValues: List<Long> = listOf(2_000, 2_100),
)

private data class FixtureEffects(
    val artifactFailure: RuntimeException? = null,
    val artifactDelayMillis: Long = 0,
    val linker: RuntimeEvidenceLinker? = null,
)

private fun session(id: String, itemCount: Int): SessionDto = SessionDto(
    sessionId = id,
    packageName = "io.github.beyondwin.fixthis.sample",
    projectRoot = "/tmp/$id",
    createdAtEpochMillis = 1,
    updatedAtEpochMillis = 1,
    screens = listOf(SnapshotDto("screen1", 1_000, displayName = "Screen", fingerprint = "frozen")),
    items = (1..itemCount).map { index ->
        AnnotationDto(
            itemId = "i$index",
            screenId = "screen1",
            createdAtEpochMillis = 1,
            updatedAtEpochMillis = 1,
            target = AnnotationTargetDto.Area(FixThisRect(0f, 0f, 1f, 1f)),
            comment = "comment $index",
        )
    },
)

private class AtomicIds(private val prefix: String = "id") {
    private val next = AtomicInteger()
    fun next(): String = "$prefix-${next.incrementAndGet()}"
}

private class FakeRuntimeEvidenceBridge(
    contexts: List<CliRuntimeEvidenceContext> = listOf(context(), context()),
    private val results: Map<CliRuntimeEvidenceKind, CliRuntimeEvidenceResult> = defaultResults(),
    private val timing: FakeBridgeTiming = FakeBridgeTiming(),
    private val coordination: FakeBridgeCoordination = FakeBridgeCoordination(),
    private val scriptedResults: ArrayDeque<CliRuntimeEvidenceResult> = ArrayDeque(),
    private val failures: FakeBridgeFailures = FakeBridgeFailures(),
) : RuntimeEvidenceBridge {
    private val contexts = ArrayDeque(contexts)
    val collectCalls = AtomicInteger()
    private val contextCalls = AtomicInteger()
    var afterFirstCollect: (() -> Unit)? = null

    override fun capabilities(packageName: String): CliRuntimeEvidenceCapabilities {
        failures.capabilitiesFailure?.let { throw it }
        if (timing.capabilitiesDelayMillis > 0) Thread.sleep(timing.capabilitiesDelayMillis)
        return CliRuntimeEvidenceCapabilities(
            baselineAvailable = true,
            supportedCollectors = setOf(
                CliRuntimeEvidenceKind.LOGCAT_WINDOW,
                CliRuntimeEvidenceKind.MEMORY_SUMMARY,
                CliRuntimeEvidenceKind.FRAME_SUMMARY,
            ),
        )
    }

    override suspend fun context(packageName: String): CliRuntimeEvidenceContext {
        failures.contextFailures[contextCalls.incrementAndGet()]?.let { throw it }
        coordination.startContextBarrier?.await()
        if (timing.contextDelayMillis > 0) delay(timing.contextDelayMillis)
        return synchronized(contexts) {
            if (contexts.size > 1) contexts.removeFirst() else contexts.first()
        }
    }

    override suspend fun collect(
        packageName: String,
        kind: CliRuntimeEvidenceKind,
        screenCapturedAtEpochMillis: Long,
    ): CliRuntimeEvidenceResult {
        collectCalls.incrementAndGet()
        val current = coordination.active.incrementAndGet()
        coordination.maximum.accumulateAndGet(current, ::maxOf)
        return try {
            synchronized(failures.collectFailures) {
                if (failures.collectFailures.isNotEmpty()) throw failures.collectFailures.removeFirst()
            }
            val delayMillis = timing.delayByKind[kind] ?: timing.collectDelayMillis
            if (delayMillis > 0) delay(delayMillis)
            if (collectCalls.get() == 1) afterFirstCollect?.invoke()
            synchronized(scriptedResults) {
                if (scriptedResults.isEmpty()) results.getValue(kind) else scriptedResults.removeFirst()
            }
        } finally {
            coordination.active.decrementAndGet()
        }
    }
}

private data class FakeBridgeTiming(
    val collectDelayMillis: Long = 0,
    val delayByKind: Map<CliRuntimeEvidenceKind, Long> = emptyMap(),
    val contextDelayMillis: Long = 0,
    val capabilitiesDelayMillis: Long = 0,
)

private data class FakeBridgeCoordination(
    val active: AtomicInteger = AtomicInteger(),
    val maximum: AtomicInteger = AtomicInteger(),
    val startContextBarrier: SuspendBarrier? = null,
)

private data class FakeBridgeFailures(
    val capabilitiesFailure: Exception? = null,
    val contextFailures: Map<Int, Exception> = emptyMap(),
    val collectFailures: ArrayDeque<Exception> = ArrayDeque(),
)

private class SuspendBarrier(private val parties: Int) {
    private val arrivals = AtomicInteger()
    private val released = CompletableDeferred<Unit>()

    suspend fun await() {
        if (arrivals.incrementAndGet() >= parties) released.complete(Unit)
        released.await()
    }
}

private class RecordingArtifactStore(
    private val failure: RuntimeException? = null,
    private val delayMillis: Long = 0,
) : RuntimeEvidenceArtifactStore {
    data class Commit(val sessionId: String, val captureId: String, val inputs: List<RuntimeEvidenceArtifactInput>)

    val commits = mutableListOf<Commit>()
    val deletes = mutableListOf<Pair<String, String?>>()

    override fun commit(
        sessionId: String,
        captureId: String,
        inputs: List<RuntimeEvidenceArtifactInput>,
    ): CommittedRuntimeEvidenceBundle {
        if (delayMillis > 0) Thread.sleep(delayMillis)
        failure?.let { throw it }
        commits += Commit(sessionId, captureId, inputs)
        val directory = ".fixthis/runtime-evidence/$sessionId/$captureId"
        return CommittedRuntimeEvidenceBundle(
            captureId,
            directory,
            inputs.associate { it.type to "$directory/${it.fileName}" },
        )
    }

    override fun deleteBundle(sessionId: String, captureId: String) {
        deletes += sessionId to captureId
    }

    override fun cleanupIncomplete() = 0
    override fun cleanupOrphans(referencedCaptureIdsBySession: Map<String, Set<String>>) = 0
    override fun deleteSession(sessionId: String) = Unit
}

private fun context() = CliRuntimeEvidenceContext(
    deviceSerial = "emulator-5554",
    packageName = "io.github.beyondwin.fixthis.sample",
    packageAvailable = true,
    pid = 101,
    installEpochMillis = 10,
    currentActivity = "MainActivity",
    bridgeProtocolVersion = "1.3",
    currentScreenFingerprint = "frozen",
)

private fun result(
    kind: CliRuntimeEvidenceKind,
    status: CliRuntimeEvidenceStatus,
    output: String,
    warnings: Set<String> = emptySet(),
    failureCode: String? = null,
) = CliRuntimeEvidenceResult(
    kind = kind,
    status = status,
    startedAtEpochMillis = 2_000,
    completedAtEpochMillis = 2_010,
    command = listOf("shell", "bounded"),
    output = output,
    warnings = warnings,
    failureCode = failureCode,
)

private fun defaultResults() = mapOf(
    CliRuntimeEvidenceKind.LOGCAT_WINDOW to result(
        CliRuntimeEvidenceKind.LOGCAT_WINDOW,
        CliRuntimeEvidenceStatus.COMPLETE,
        "no matching line",
    ),
    CliRuntimeEvidenceKind.MEMORY_SUMMARY to result(
        CliRuntimeEvidenceKind.MEMORY_SUMMARY,
        CliRuntimeEvidenceStatus.COMPLETE,
        "TOTAL PSS: 1234",
    ),
    CliRuntimeEvidenceKind.FRAME_SUMMARY to result(
        CliRuntimeEvidenceKind.FRAME_SUMMARY,
        CliRuntimeEvidenceStatus.COMPLETE,
        "Janky frames: 1",
    ),
)
