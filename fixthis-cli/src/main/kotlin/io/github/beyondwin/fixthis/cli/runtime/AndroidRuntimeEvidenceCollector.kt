package io.github.beyondwin.fixthis.cli.runtime

import io.github.beyondwin.fixthis.cli.AdbExecutionResult
import io.github.beyondwin.fixthis.cli.AdbFacade
import java.time.ZoneId

class AndroidRuntimeEvidenceCollector(
    private val adb: AdbFacade,
    private val deviceSerial: String,
    private val limits: CliRuntimeEvidenceLimits = CliRuntimeEvidenceLimits(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    fun capabilities(packageName: String): CliRuntimeEvidenceCapabilities = collectContext(packageName, includeInstall = false).context.capabilities(limits)

    fun context(packageName: String): CliRuntimeEvidenceContext = collectContext(packageName).context

    fun collect(
        packageName: String,
        kind: CliRuntimeEvidenceKind,
        screenCapturedAtEpochMillis: Long,
    ): CliRuntimeEvidenceResult {
        val startedAt = clock()
        val baseline = collectContext(packageName, includeInstall = kind == CliRuntimeEvidenceKind.CONTEXT)
        val plan = RuntimeEvidenceCommandPlanner.baseline(
            packageName = packageName,
            pid = baseline.context.pid,
            logcatSince = if (kind == CliRuntimeEvidenceKind.LOGCAT_WINDOW && baseline.context.pid != null) {
                adb.logcatSince(screenCapturedAtEpochMillis, clock)
            } else {
                null
            },
        )
        if (kind != CliRuntimeEvidenceKind.CONTEXT && !baseline.context.packageAvailable) {
            return unavailableResult(startedAt, kind, RuntimeEvidenceFailure.PACKAGE_NOT_AVAILABLE)
        }
        return when (kind) {
            CliRuntimeEvidenceKind.CONTEXT -> contextResult(startedAt, baseline)
            CliRuntimeEvidenceKind.LOGCAT_WINDOW -> logcatResult(startedAt, baseline.context.pid, plan)
            CliRuntimeEvidenceKind.MEMORY_SUMMARY -> if (baseline.context.pid == null) {
                unavailableResult(startedAt, kind, RuntimeEvidenceFailure.PROCESS_NOT_RUNNING)
            } else {
                singleResult(startedAt, kind, plan.memory)
            }
            CliRuntimeEvidenceKind.FRAME_SUMMARY -> if (baseline.context.pid == null) {
                unavailableResult(startedAt, kind, RuntimeEvidenceFailure.PROCESS_NOT_RUNNING)
            } else {
                singleResult(startedAt, kind, plan.frame)
            }
        }
    }

    private fun collectContext(packageName: String, includeInstall: Boolean = true): CollectedContext {
        val plan = RuntimeEvidenceCommandPlanner.context(packageName)
        val commands = if (includeInstall) plan.allCommands() else listOf(plan.packagePath, plan.pid)
        val results = readConcurrently(commands.map { command -> { execute(command) } })
        val (packagePath, pid) = results
        val packageInfo = results.getOrNull(2)
        val context = CliRuntimeEvidenceContext(
            deviceSerial = deviceSerial,
            packageName = packageName,
            packageAvailable = packagePath.exitCode == 0 && packagePath.stdout.lineSequence().any { it.trim().startsWith("package:") },
            pid = if (pid.exitCode == 0) RuntimeEvidenceParsers.pid(pid.stdout) else null,
            installEpochMillis = if (packageInfo?.exitCode == 0) {
                RuntimeEvidenceParsers.lastUpdateEpochMillis(packageInfo.stdout, zoneId)
            } else {
                null
            },
            currentActivity = null,
            bridgeProtocolVersion = null,
            currentScreenFingerprint = null,
        )
        return CollectedContext(context, plan, results)
    }

    private fun contextResult(startedAt: Long, baseline: CollectedContext): CliRuntimeEvidenceResult {
        val warnings = baseline.results.flatMapTo(linkedSetOf()) { RuntimeEvidenceParsers.warnings(it) }
        val failures = baseline.results.map(RuntimeEvidenceParsers::failure)
        val output = RuntimeEvidenceResultSupport.mergeBounded(
            listOf(
                "package" to baseline.results[0],
                "pid" to baseline.results[1],
                "package_info" to baseline.results[2],
            ),
            limits.baselineBytes,
        )
        return CliRuntimeEvidenceResult(
            kind = CliRuntimeEvidenceKind.CONTEXT,
            status = RuntimeEvidenceResultSupport.aggregateStatus(failures, warnings),
            startedAtEpochMillis = startedAt,
            completedAtEpochMillis = clock(),
            command = baseline.plan.packagePath.arguments,
            output = output,
            warnings = warnings,
            failureCode = failures.firstOrNull { it != RuntimeEvidenceFailure.NONE }?.code,
        )
    }

    private fun logcatResult(
        startedAt: Long,
        pid: Int?,
        plan: RuntimeEvidenceCommandPlan,
    ): CliRuntimeEvidenceResult {
        val warnings = linkedSetOf<String>()
        val timestamp = plan.appLog.arguments.valueAfter("-T")
        val reads = readConcurrently(
            listOf(
                {
                    if (pid == null) {
                        LogRead(command = emptyList(), result = emptyResult(), failure = RuntimeEvidenceFailure.PROCESS_NOT_RUNNING)
                    } else {
                        collectAppLog(pid, timestamp, warnings)
                    }
                },
                {
                    val result = execute(plan.crashLog)
                    LogRead(plan.crashLog.arguments, result, RuntimeEvidenceParsers.failure(result.logcatDiagnostics()))
                },
                {
                    val result = execute(plan.exitInfo)
                    LogRead(plan.exitInfo.arguments, result, RuntimeEvidenceParsers.failure(result))
                },
            ),
        )
        val (app, crash, exit) = reads
        reads.flatMapTo(warnings) { RuntimeEvidenceParsers.warnings(it.result) }
        val failures = reads.map { it.failure }
        return CliRuntimeEvidenceResult(
            kind = CliRuntimeEvidenceKind.LOGCAT_WINDOW,
            status = RuntimeEvidenceResultSupport.aggregateStatus(failures, warnings),
            startedAtEpochMillis = startedAt,
            completedAtEpochMillis = clock(),
            command = app.command,
            output = RuntimeEvidenceResultSupport.mergeBounded(
                listOf("app_logcat" to app.result, "crash_logcat" to crash.result, "exit_info" to exit.result),
                limits.logcatBytes,
            ),
            warnings = warnings,
            failureCode = failures.firstOrNull { it != RuntimeEvidenceFailure.NONE }?.code,
        )
    }

    private fun collectAppLog(
        pid: Int,
        timestamp: String?,
        warnings: MutableSet<String>,
    ): LogRead {
        var usePid = true
        var useTimestamp = timestamp != null
        repeat(MAX_LOGCAT_ATTEMPTS) {
            val command = RuntimeEvidenceCommandPlanner.appLog(
                pid = pid.takeIf { usePid },
                logcatSince = timestamp.takeIf { useTimestamp },
            )
            val result = execute(command)
            val diagnostics = result.logcatDiagnostics()
            val failure = RuntimeEvidenceParsers.failure(diagnostics)
            if (failure != RuntimeEvidenceFailure.UNSUPPORTED) {
                return LogRead(command.arguments, result, failure)
            }
            val changed = when (RuntimeEvidenceParsers.unsupportedLogcatOption(diagnostics)) {
                UnsupportedLogcatOption.PID -> usePid.disable(warnings, "pid_filter_unsupported") { usePid = false }
                UnsupportedLogcatOption.TIMESTAMP -> useTimestamp.disable(warnings, "timestamp_filter_unsupported") { useTimestamp = false }
                UnsupportedLogcatOption.BOTH -> {
                    val pidChanged = usePid.disable(warnings, "pid_filter_unsupported") { usePid = false }
                    val timestampChanged = useTimestamp.disable(warnings, "timestamp_filter_unsupported") { useTimestamp = false }
                    pidChanged || timestampChanged
                }
                UnsupportedLogcatOption.UNKNOWN -> false
            }
            if (!changed) return LogRead(command.arguments, result, failure)
        }
        error("Logcat fallback attempts exceeded their fixed option state space")
    }

    private fun singleResult(
        startedAt: Long,
        kind: CliRuntimeEvidenceKind,
        command: RuntimeEvidenceCommand,
    ): CliRuntimeEvidenceResult {
        val result = execute(command)
        val failure = RuntimeEvidenceParsers.failure(result)
        val warnings = RuntimeEvidenceParsers.warnings(result)
        val output = RuntimeEvidenceResultSupport.output(result)
        return CliRuntimeEvidenceResult(
            kind = kind,
            status = RuntimeEvidenceResultSupport.status(failure, warnings, output.isNotBlank()),
            startedAtEpochMillis = startedAt,
            completedAtEpochMillis = clock(),
            command = command.arguments,
            output = RuntimeEvidenceResultSupport.boundedUtf8(output, limits.summaryBytes),
            warnings = warnings,
            failureCode = failure.code,
        )
    }

    private fun unavailableResult(
        startedAt: Long,
        kind: CliRuntimeEvidenceKind,
        failure: RuntimeEvidenceFailure,
    ): CliRuntimeEvidenceResult = CliRuntimeEvidenceResult(
        kind = kind,
        status = CliRuntimeEvidenceStatus.FAILED,
        startedAtEpochMillis = startedAt,
        completedAtEpochMillis = clock(),
        command = emptyList(),
        output = "",
        failureCode = failure.code,
    )

    private fun execute(command: RuntimeEvidenceCommand): AdbExecutionResult = adb.execute(command.arguments, command.limits)

    private data class CollectedContext(
        val context: CliRuntimeEvidenceContext,
        val plan: RuntimeEvidenceContextPlan,
        val results: List<AdbExecutionResult>,
    )

    private data class LogRead(
        val command: List<String>,
        val result: AdbExecutionResult,
        val failure: RuntimeEvidenceFailure,
    )

    private companion object {
        const val MAX_LOGCAT_ATTEMPTS = 3

        fun emptyResult() = AdbExecutionResult(0, "", "", false, false, false)

        fun List<String>.valueAfter(option: String): String? = indexOf(option)
            .takeIf { it >= 0 }
            ?.let { getOrNull(it + 1) }

        inline fun Boolean.disable(
            warnings: MutableSet<String>,
            warning: String,
            disable: () -> Unit,
        ): Boolean {
            if (!this) return false
            disable()
            warnings += warning
            return true
        }
    }
}

/**
 * The screen time comes from this computer, but logcat filters by the device clock.
 * Reading the computer clock last and the device clock in whole seconds can only move
 * the start earlier, so the window never loses its lookback.
 */
private fun AdbFacade.logcatSince(screenCapturedAtEpochMillis: Long, clock: () -> Long): String? {
    if (screenCapturedAtEpochMillis <= 0) return null
    val command = RuntimeEvidenceCommandPlanner.deviceClock()
    val probe = execute(command.arguments, command.limits)
    val deviceNow = if (probe.exitCode == 0) RuntimeEvidenceParsers.deviceClockEpochMillis(probe.stdout) else null
    val deviceOffsetMillis = deviceNow?.minus(clock()) ?: 0L
    return RuntimeEvidenceResultSupport.logcatSince(screenCapturedAtEpochMillis + deviceOffsetMillis)
}

// Both logcat commands use -v epoch. Message text is evidence, including
// messages about unsupported features. Only diagnostics may trigger fallback.
private val epochRecord = Regex("""^\s*\d+\.\d+\s+\d+\s+\d+\s+[A-Z]\s""")

private fun AdbExecutionResult.logcatDiagnostics(): AdbExecutionResult = copy(
    stdout = stdout.lineSequence().filterNot(epochRecord::containsMatchIn).joinToString("\n"),
)
