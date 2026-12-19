package io.github.beyondwin.fixthis.cli.runtime

import io.github.beyondwin.fixthis.cli.AdbDevice
import io.github.beyondwin.fixthis.cli.AdbExecutionLimits
import io.github.beyondwin.fixthis.cli.AdbExecutionResult
import io.github.beyondwin.fixthis.cli.AdbFacade
import io.github.beyondwin.fixthis.cli.BridgeClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AndroidRuntimeEvidenceCollectorTest {
    @Test
    fun baselineCollectorsCheckLivePidWithoutReadingUnusedInstallMetadata() {
        val adb = evidenceAdb("123") { result(stdout = "line") }
        val sample = AndroidRuntimeEvidenceCollector(adb, "phone")
        val pkg = "io.example.app"
        sample.capabilities(pkg)
        for (kind in CliRuntimeEvidenceKind.entries.filterNot { it == CliRuntimeEvidenceKind.CONTEXT }) {
            sample.collect(pkg, kind, 1_000L)
        }
        val commands = adb.executions.map { it.first }
        assertEquals(4, commands.count { it == listOf("shell", "pidof", pkg) })
        assertEquals(4, commands.count { it == listOf("shell", "pm", "path", pkg) })
        assertFalse(commands.any { it == listOf("shell", "dumpsys", "package", pkg) })
        sample.context(pkg)
        assertEquals(1, adb.executions.count { it.first == listOf("shell", "dumpsys", "package", pkg) })
    }

    @Test
    fun independentReadsDoNotWaitForEachOther() {
        val packageAndPid = CountDownLatch(2)
        val logs = CountDownLatch(3)
        val adb = RecordingAdbFacade { arguments, _ ->
            when {
                arguments.take(2) == listOf("shell", "date") -> result(stdout = "1720779305")
                "pm" in arguments || "pidof" in arguments -> {
                    packageAndPid.countDown()
                    assertTrue(packageAndPid.await(5, TimeUnit.SECONDS))
                    result(stdout = if ("pm" in arguments) "package:/base.apk" else "123")
                }
                else -> {
                    logs.countDown()
                    assertTrue(logs.await(5, TimeUnit.SECONDS))
                    result(
                        stdout = if ("exit-info" in arguments) {
                            "exit line"
                        } else if ("-b" in arguments) {
                            "crash line"
                        } else {
                            "app line"
                        },
                    )
                }
            }
        }

        val evidence = collector(adb).collect("io.example.app", CliRuntimeEvidenceKind.LOGCAT_WINDOW, 1_720_779_300_000L)

        assertEquals(CliRuntimeEvidenceStatus.COMPLETE, evidence.status)
        val sections = listOf("app line", "crash line", "exit line").map(evidence.output::indexOf)
        assertEquals(sections.sorted(), sections)
        assertTrue(sections.all { it >= 0 })
    }

    @Test
    fun slowAdbContextOverlapsOptionalBridgeEnrichmentAndSurvivesMissingBridge() {
        val enrichment = CountDownLatch(1)
        val base = evidenceAdb("123") { error("unexpected evidence request") }
        val adb = object : AdbFacade by base {
            override fun devices() = listOf(AdbDevice("phone", "device"))
            override fun forDevice(serial: String?) = this
            override fun runAsCat(packageName: String, path: String): String {
                enrichment.countDown()
                error("no session")
            }
            override fun execute(arguments: List<String>, limits: AdbExecutionLimits): AdbExecutionResult {
                assertTrue(enrichment.await(1, TimeUnit.SECONDS))
                return base.execute(arguments, limits)
            }
        }
        val context = BridgeClient(adb).runtimeEvidenceContext("io.example.app")
        assertEquals(123, context.pid)
        assertEquals("phone", context.deviceSerial)
        assertEquals(null, context.currentScreenFingerprint)
    }

    @Test
    fun contextParsesPackagePidAndInstallTimeWithContextLimits() {
        val adb = RecordingAdbFacade { arguments, _ ->
            when (arguments) {
                listOf("shell", "pm", "path", "io.example.app") -> result(stdout = "package:/data/app/base.apk\n")
                listOf("shell", "pidof", "io.example.app") -> result(stdout = "123\n")
                listOf("shell", "dumpsys", "package", "io.example.app") -> result(stdout = "lastUpdateTime=2024-07-12 10:14:58\n")
                else -> error("Unexpected command: $arguments")
            }
        }
        val collector = AndroidRuntimeEvidenceCollector(
            adb = adb,
            deviceSerial = "emulator-5554",
            clock = { 100L },
            zoneId = ZoneId.of("UTC"),
        )

        val context = collector.context("io.example.app")

        assertTrue(context.packageAvailable)
        assertEquals(123, context.pid)
        assertEquals(1_720_779_298_000L, context.installEpochMillis)
        assertTrue(adb.executions.all { it.second == AdbExecutionLimits(750, 128 * 1024, 128 * 1024) })
    }

    @Test
    fun epochLogMessagesAreEvidenceAndCannotDisableFilters() {
        val appMessage = "1797076152.456   123   123 W App: not supported: --pid -T"
        val crashMessage = "1797076152.457   234   235 E App: Permission denied"
        val adb = evidenceAdb(pid = "123") { arguments ->
            when {
                arguments.first() != "logcat" -> result(stdout = "exit info")
                "-b" in arguments -> result(stdout = crashMessage)
                else -> result(stdout = appMessage)
            }
        }

        val evidence = collector(adb).collect("io.example.app", CliRuntimeEvidenceKind.LOGCAT_WINDOW, 1_720_779_300_000L)

        assertEquals(CliRuntimeEvidenceStatus.COMPLETE, evidence.status)
        assertTrue(evidence.output.contains(appMessage))
        assertTrue(evidence.output.contains(crashMessage))
        assertEquals(2, adb.executions.count { it.first.first() == "logcat" })
    }

    @Test
    fun logcatStillReportsCommandErrorsAlongsideEpochRecords() {
        val adb = evidenceAdb(pid = "123") { arguments ->
            when {
                arguments.first() != "logcat" -> result(stdout = "exit info")
                "-b" in arguments -> result(stdout = "Permission Denial: not allowed")
                else -> result(stdout = "1797076152.456  123  123 I App: log", stderr = "Permission denied")
            }
        }

        val evidence = collector(adb).collect("io.example.app", CliRuntimeEvidenceKind.LOGCAT_WINDOW, 0L)

        assertEquals(CliRuntimeEvidenceStatus.PARTIAL, evidence.status)
        assertEquals("permission_denied", evidence.failureCode)
    }

    @Test
    fun logcatFallsBackWhenTimestampFilteringIsUnsupportedAndMergesBoundedSources() {
        val adb = RecordingAdbFacade { arguments, _ ->
            when {
                arguments == listOf("shell", "pm", "path", "io.example.app") -> result(stdout = "package:/base.apk")
                arguments == listOf("shell", "pidof", "io.example.app") -> result(stdout = "123")
                arguments.take(2) == listOf("shell", "dumpsys") && arguments.getOrNull(2) == "package" -> result(stdout = "")
                arguments == deviceClockCommand -> result(stdout = "0")
                "-T" in arguments -> result(exitCode = 1, stderr = "Unknown option -T")
                arguments.take(1) == listOf("logcat") && "--pid" in arguments -> result(stdout = "app line\n")
                arguments.take(3) == listOf("logcat", "-b", "crash") -> result(stdout = "crash line\n")
                arguments.take(4) == listOf("shell", "dumpsys", "activity", "exit-info") -> result(stdout = "exit line\n")
                else -> error("Unexpected command: $arguments")
            }
        }
        val collector = AndroidRuntimeEvidenceCollector(
            adb = adb,
            deviceSerial = "emulator-5554",
            clock = { 100L },
            zoneId = ZoneId.of("UTC"),
        )

        val evidence = collector.collect(
            packageName = "io.example.app",
            kind = CliRuntimeEvidenceKind.LOGCAT_WINDOW,
            screenCapturedAtEpochMillis = Instant.parse("2024-07-12T10:15:00Z").toEpochMilli(),
        )

        assertEquals(CliRuntimeEvidenceStatus.PARTIAL, evidence.status)
        assertTrue("timestamp_filter_unsupported" in evidence.warnings)
        assertTrue(evidence.output.contains("app line"))
        assertTrue(evidence.output.contains("crash line"))
        assertTrue(evidence.output.contains("exit line"))
        assertTrue(adb.executions.any { (_, limits) -> limits == AdbExecutionLimits(1_500, 512 * 1024, 512 * 1024) })
    }

    @Test
    fun collectorMapsTimeoutAndTruncationToPartialNeutralResults() {
        val adb = RecordingAdbFacade { arguments, _ ->
            when {
                arguments == listOf("shell", "pm", "path", "io.example.app") -> result(stdout = "package:/base.apk")
                arguments == listOf("shell", "pidof", "io.example.app") -> result(stdout = "123")
                arguments.take(2) == listOf("shell", "dumpsys") && arguments.getOrNull(2) == "package" -> result(stdout = "")
                arguments.take(3) == listOf("shell", "dumpsys", "meminfo") -> result(
                    exitCode = null,
                    stdout = "TOTAL PSS: 42",
                    timedOut = true,
                    stdoutTruncated = true,
                )
                else -> error("Unexpected command: $arguments")
            }
        }
        val collector = AndroidRuntimeEvidenceCollector(adb, "emulator-5554", clock = sequenceOf(1L, 2L).iterator()::next)

        val evidence = collector.collect("io.example.app", CliRuntimeEvidenceKind.MEMORY_SUMMARY, 0L)

        assertEquals(CliRuntimeEvidenceStatus.PARTIAL, evidence.status)
        assertEquals("timeout", evidence.failureCode)
        assertTrue("output_truncated" in evidence.warnings)
        assertEquals(AdbExecutionLimits(1_250, 128 * 1024, 128 * 1024), adb.executions.last().second)
    }

    @Test
    fun pidFilterUnsupportedRetriesWithoutPidButKeepsTimestamp() {
        val adb = evidenceAdb(pid = "123") { arguments ->
            when {
                arguments.firstOrNull() == "logcat" && "--pid" in arguments -> result(exitCode = 1, stderr = "Unknown option --pid")
                arguments.firstOrNull() == "logcat" && "-b" !in arguments -> result(stdout = "bounded app line")
                arguments.take(3) == listOf("logcat", "-b", "crash") -> result(stdout = "crash line")
                arguments.take(4) == listOf("shell", "dumpsys", "activity", "exit-info") -> result(stdout = "exit line")
                else -> error("Unexpected evidence command: $arguments")
            }
        }

        val evidence = collector(adb).collect("io.example.app", CliRuntimeEvidenceKind.LOGCAT_WINDOW, 1_720_779_300_000L)
        val appCommands = adb.executions.map { it.first }.filter { it.firstOrNull() == "logcat" && "-b" !in it }

        assertEquals(2, appCommands.size)
        assertTrue("--pid" in appCommands.first())
        assertFalse("--pid" in appCommands.last())
        assertTrue("-T" in appCommands.last())
        assertTrue("pid_filter_unsupported" in evidence.warnings)
        assertFalse("timestamp_filter_unsupported" in evidence.warnings)
    }

    @Test
    fun combinedUnsupportedLogcatOptionsConvergeWithoutLooping() {
        var appAttempts = 0
        val adb = evidenceAdb(pid = "123") { arguments ->
            when {
                arguments.firstOrNull() == "logcat" && "-b" !in arguments -> {
                    appAttempts += 1
                    when (appAttempts) {
                        1 -> result(exitCode = 1, stderr = "Unknown option --pid")
                        2 -> result(exitCode = 1, stderr = "Unknown option -T")
                        else -> result(stdout = "bounded tail")
                    }
                }
                arguments.take(3) == listOf("logcat", "-b", "crash") -> result(stdout = "crash line")
                arguments.take(4) == listOf("shell", "dumpsys", "activity", "exit-info") -> result(stdout = "exit line")
                else -> error("Unexpected evidence command: $arguments")
            }
        }

        val evidence = collector(adb).collect("io.example.app", CliRuntimeEvidenceKind.LOGCAT_WINDOW, 1_720_779_300_000L)
        val finalAppCommand = adb.executions.map { it.first }.filter { it.firstOrNull() == "logcat" && "-b" !in it }.last()

        assertEquals(3, appAttempts)
        assertFalse("--pid" in finalAppCommand)
        assertFalse("-T" in finalAppCommand)
        assertTrue("pid_filter_unsupported" in evidence.warnings)
        assertTrue("timestamp_filter_unsupported" in evidence.warnings)
    }

    @Test
    fun missingPidFailsClosedForAppLogButKeepsCrashAndExitEvidence() {
        val adb = evidenceAdb(pid = "") { arguments ->
            when {
                arguments.take(3) == listOf("logcat", "-b", "crash") -> result(stdout = "crash line")
                arguments.take(4) == listOf("shell", "dumpsys", "activity", "exit-info") -> result(stdout = "exit line")
                else -> error("Unsafe or unexpected evidence command: $arguments")
            }
        }

        val evidence = collector(adb).collect("io.example.app", CliRuntimeEvidenceKind.LOGCAT_WINDOW, 1_720_779_300_000L)

        assertTrue(adb.executions.none { (arguments, _) -> arguments.firstOrNull() == "logcat" && "-b" !in arguments })
        assertEquals(CliRuntimeEvidenceStatus.PARTIAL, evidence.status)
        assertEquals("process_not_running", evidence.failureCode)
        assertTrue(evidence.output.contains("crash line"))
        assertTrue(evidence.output.contains("exit line"))
    }

    @Test
    fun missingPidFailsClosedForMemoryAndFrameCollectors() {
        CliRuntimeEvidenceKind.entries
            .filter { it == CliRuntimeEvidenceKind.MEMORY_SUMMARY || it == CliRuntimeEvidenceKind.FRAME_SUMMARY }
            .forEach { kind ->
                val adb = evidenceAdb(pid = "") { arguments -> error("Unsafe evidence command: $arguments") }

                val evidence = collector(adb).collect("io.example.app", kind, 0L)

                assertEquals(CliRuntimeEvidenceStatus.FAILED, evidence.status)
                assertEquals("process_not_running", evidence.failureCode)
                assertTrue(adb.executions.none { (arguments, _) -> "meminfo" in arguments || "gfxinfo" in arguments })
            }
    }

    @Test
    fun timeoutWithoutUsableOutputFailsWhileBoundedOutputIsPartial() {
        listOf("" to CliRuntimeEvidenceStatus.FAILED, "TOTAL PSS: 42" to CliRuntimeEvidenceStatus.PARTIAL).forEach { (stdout, expected) ->
            val adb = evidenceAdb(pid = "123") { arguments ->
                when {
                    arguments.take(3) == listOf("shell", "dumpsys", "meminfo") -> result(exitCode = null, stdout = stdout, timedOut = true)
                    else -> error("Unexpected evidence command: $arguments")
                }
            }

            val evidence = collector(adb).collect("io.example.app", CliRuntimeEvidenceKind.MEMORY_SUMMARY, 0L)

            assertEquals(expected, evidence.status)
            assertEquals("timeout", evidence.failureCode)
        }
    }

    @Test
    fun logcatSinceUsesEpochMillisIndependentlyOfHostZone() {
        val timestamps = listOf(ZoneId.of("Pacific/Honolulu"), ZoneId.of("Asia/Seoul")).map { zone ->
            val adb = evidenceAdb(pid = "123") { arguments ->
                when {
                    arguments.firstOrNull() == "logcat" && "-b" !in arguments -> result(stdout = "app line")
                    arguments.take(3) == listOf("logcat", "-b", "crash") -> result(stdout = "crash line")
                    arguments.take(4) == listOf("shell", "dumpsys", "activity", "exit-info") -> result(stdout = "exit line")
                    else -> error("Unexpected evidence command: $arguments")
                }
            }
            AndroidRuntimeEvidenceCollector(adb, "emulator-5554", zoneId = zone)
                .collect("io.example.app", CliRuntimeEvidenceKind.LOGCAT_WINDOW, 1_720_779_300_000L)
            val command = adb.executions.map { it.first }.first { it.firstOrNull() == "logcat" && "-b" !in it }
            command[command.indexOf("-T") + 1]
        }

        assertEquals(listOf("1720779298.000", "1720779298.000"), timestamps)
    }

    @Test
    fun logcatWindowFollowsADeviceClockThatDiffersFromTheHost() {
        val screenAt = 1_720_779_300_000L
        val hostNow = screenAt + 5_400L
        mapOf(
            // Thirty seconds behind, level and thirty seconds ahead; the device reports whole seconds.
            "1720779275\n" to "1720779267.600",
            "1720779305\n" to "1720779297.600",
            "1720779335\n" to "1720779327.600",
        ).forEach { (deviceClock, expectedSince) ->
            assertEquals(expectedSince, logcatSince(result(stdout = deviceClock), screenAt, hostNow))
        }
    }

    @Test
    fun logcatWindowKeepsHostTimeWhenTheDeviceClockIsUnreadable() {
        listOf(
            result(exitCode = 1, stderr = "date: not found"),
            result(stdout = "+%s"),
            result(stdout = "0"),
            result(exitCode = null, timedOut = true),
        ).forEach { probe ->
            assertEquals("1720779298.000", logcatSince(probe, 1_720_779_300_000L, 1_720_779_305_400L))
        }
    }

    private fun logcatSince(deviceClock: AdbExecutionResult, screenAt: Long, hostNow: Long): String {
        val adb = evidenceAdb(pid = "123", deviceClock = deviceClock) { result(stdout = "line") }
        val evidence = AndroidRuntimeEvidenceCollector(adb, "emulator-5554", clock = { hostNow })
            .collect("io.example.app", CliRuntimeEvidenceKind.LOGCAT_WINDOW, screenAt)
        assertEquals(CliRuntimeEvidenceStatus.COMPLETE, evidence.status)
        return evidence.command[evidence.command.indexOf("-T") + 1]
    }

    private fun evidenceAdb(
        pid: String,
        deviceClock: AdbExecutionResult = result(exitCode = 1, stderr = "date: not found"),
        evidenceHandler: (List<String>) -> AdbExecutionResult,
    ): RecordingAdbFacade = RecordingAdbFacade { arguments, _ ->
        when {
            arguments == listOf("shell", "pm", "path", "io.example.app") -> result(stdout = "package:/base.apk")
            arguments == listOf("shell", "pidof", "io.example.app") -> result(stdout = pid)
            arguments.take(3) == listOf("shell", "dumpsys", "package") -> result(stdout = "")
            arguments == deviceClockCommand -> deviceClock
            else -> evidenceHandler(arguments)
        }
    }

    private fun collector(adb: AdbFacade): AndroidRuntimeEvidenceCollector = AndroidRuntimeEvidenceCollector(
        adb = adb,
        deviceSerial = "emulator-5554",
        clock = { 1L },
    )

    private class RecordingAdbFacade(
        private val handler: (List<String>, AdbExecutionLimits) -> AdbExecutionResult,
    ) : AdbFacade {
        val executions: MutableList<Pair<List<String>, AdbExecutionLimits>> = Collections.synchronizedList(mutableListOf())

        override fun devices(): List<AdbDevice> = emptyList()
        override fun execute(arguments: List<String>, limits: AdbExecutionLimits): AdbExecutionResult {
            executions += arguments to limits
            return handler(arguments, limits)
        }
        override fun runAsCat(packageName: String, path: String): String = error("not used")
        override fun forward(localPort: Int, socketAddress: String) = error("not used")
        override fun removeForward(localPort: Int) = error("not used")
        override fun pull(androidPath: String, destination: File) = error("not used")
        override fun launchApp(packageName: String) = error("not used")
    }

    private companion object {
        val deviceClockCommand = listOf("shell", "date", "+%s")

        fun result(
            exitCode: Int? = 0,
            stdout: String = "",
            stderr: String = "",
            timedOut: Boolean = false,
            stdoutTruncated: Boolean = false,
        ) = AdbExecutionResult(exitCode, stdout, stderr, timedOut, stdoutTruncated, false)
    }
}
