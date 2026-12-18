package io.github.beyondwin.fixthis.mcp.session.bridge

import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceCapabilities
import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceContext
import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceKind
import io.github.beyondwin.fixthis.cli.runtime.CliRuntimeEvidenceResult

interface RuntimeEvidenceBridge {
    fun capabilities(packageName: String): CliRuntimeEvidenceCapabilities

    suspend fun context(packageName: String): CliRuntimeEvidenceContext

    suspend fun collect(
        packageName: String,
        kind: CliRuntimeEvidenceKind,
        screenCapturedAtEpochMillis: Long,
    ): CliRuntimeEvidenceResult

    fun capabilitiesForCapture(context: CliRuntimeEvidenceContext): CliRuntimeEvidenceCapabilities = capabilitiesForDevice(context.packageName, context.deviceSerial)

    fun capabilitiesForDevice(
        packageName: String,
        deviceSerial: String,
    ): CliRuntimeEvidenceCapabilities = capabilities(packageName)

    suspend fun contextForDevice(
        packageName: String,
        deviceSerial: String,
    ): CliRuntimeEvidenceContext = context(packageName)

    suspend fun collectForDevice(
        packageName: String,
        deviceSerial: String,
        kind: CliRuntimeEvidenceKind,
        screenCapturedAtEpochMillis: Long,
    ): CliRuntimeEvidenceResult = collect(packageName, kind, screenCapturedAtEpochMillis)
}

internal class UnavailableRuntimeEvidenceBridge : RuntimeEvidenceBridge {
    override fun capabilities(packageName: String): CliRuntimeEvidenceCapabilities = CliRuntimeEvidenceCapabilities(
        baselineAvailable = false,
        supportedCollectors = emptySet(),
    )

    override suspend fun context(packageName: String): CliRuntimeEvidenceContext = error(
        "Runtime evidence collection is unavailable for this bridge",
    )

    override suspend fun collect(
        packageName: String,
        kind: CliRuntimeEvidenceKind,
        screenCapturedAtEpochMillis: Long,
    ): CliRuntimeEvidenceResult = error("Runtime evidence collection is unavailable for this bridge")
}
