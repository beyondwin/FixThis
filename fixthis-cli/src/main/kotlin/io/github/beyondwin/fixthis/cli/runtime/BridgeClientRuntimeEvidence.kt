package io.github.beyondwin.fixthis.cli.runtime

import io.github.beyondwin.fixthis.cli.BridgeClient
import io.github.beyondwin.fixthis.cli.bridge.BridgeRequestScope
import io.github.beyondwin.fixthis.cli.screenSnapshotParams
import io.github.beyondwin.fixthis.compose.core.domain.snapshot.SnapshotFingerprint
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val RUNTIME_EVIDENCE_BRIDGE_TIMEOUT_MILLIS = 1_250L
private const val RUNTIME_EVIDENCE_ENRICHMENT_DEADLINE_MILLIS = 1_500L

// Leaves most of the enrichment deadline for the screen capture that waits for this lookup.
private const val FOCUS_LOOKUP_TIMEOUT_MILLIS = 500L

// The status request, the focus lookup, and the screen capture.
private const val ENRICHMENT_REQUESTS = 3

fun BridgeClient.runtimeEvidenceCapabilities(
    packageName: String,
    deviceSerial: String? = null,
): CliRuntimeEvidenceCapabilities {
    val scope = runtimeEvidenceScope(deviceSerial)
    return AndroidRuntimeEvidenceCollector(scope.adb, scope.deviceSerial()).capabilities(packageName)
}

fun BridgeClient.runtimeEvidenceContext(
    packageName: String,
    deviceSerial: String? = null,
): CliRuntimeEvidenceContext {
    val scope = runtimeEvidenceScope(deviceSerial)
    RuntimeEvidenceCommandPlanner.validatePackageName(packageName)
    return runtimeEvidenceBridgeContext(scope, packageName)
}

fun BridgeClient.collectRuntimeEvidence(
    packageName: String,
    kind: CliRuntimeEvidenceKind,
    screenCapturedAtEpochMillis: Long,
    deviceSerial: String? = null,
): CliRuntimeEvidenceResult {
    // The capture checks a given device at its start and end, so do not list devices for each collector.
    val scope = runtimeEvidenceScope(deviceSerial, checkDevice = false)
    return AndroidRuntimeEvidenceCollector(scope.adb, scope.deviceSerial()).collect(
        packageName = packageName,
        kind = kind,
        screenCapturedAtEpochMillis = screenCapturedAtEpochMillis,
    )
}

private fun BridgeClient.runtimeEvidenceScope(deviceSerial: String?, checkDevice: Boolean = true): BridgeRequestScope {
    val scope = runtimeEvidenceRequestScope(deviceSerial, checkDevice)
    if (scope.selectedDeviceSerial != null) return scope
    val serial = scope.adb.devices().single { it.state == "device" }.serial
    return BridgeRequestScope(selectedDeviceSerial = serial, adb = scope.adb.forDevice(serial))
}

private fun BridgeClient.runtimeEvidenceBridgeContext(
    scope: BridgeRequestScope,
    packageName: String,
): CliRuntimeEvidenceContext {
    val executor = Executors.newFixedThreadPool(ENRICHMENT_REQUESTS) { task ->
        thread(start = false, isDaemon = true, name = "fixthis-runtime-evidence-bridge", block = task::run)
    }
    return try {
        val statusRequest = executor.submit<JsonObject?> {
            runtimeEvidenceRequest(scope, packageName, "status")
        }
        // The preview sends the focused window too; without it a permission dialog changes the fingerprint.
        val focusRequest = executor.submit<String?> { scope.adb.currentFocusOutput() }
        val snapshotRequest = executor.submit<ScreenObservation> {
            val focus = focusRequest.getBefore(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(FOCUS_LOOKUP_TIMEOUT_MILLIS))
            ScreenObservation(
                snapshot = runtimeEvidenceRequest(
                    scope,
                    packageName,
                    "captureScreenSnapshot",
                    scope.screenSnapshotParams(focus),
                ),
                focusKnown = focus != null,
            )
        }
        val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(RUNTIME_EVIDENCE_ENRICHMENT_DEADLINE_MILLIS)
        // The bridge and ADB reads are independent and share this capture's device scope.
        val adbContext = AndroidRuntimeEvidenceCollector(scope.adb, scope.deviceSerial()).context(packageName)
        val status = statusRequest.getBefore(deadlineNanos)
        val screen = snapshotRequest.getBefore(deadlineNanos)
        // Keep the install time from ADB. The app reports it in milliseconds and ADB in seconds,
        // so using whichever answered would make one install look like two.
        adbContext.copy(
            currentActivity = status.stringValue("activity") ?: screen?.snapshot.stringValue("activity"),
            bridgeProtocolVersion = status.stringValue("bridgeProtocolVersion"),
            currentScreenFingerprint = screen?.fingerprint(),
        )
    } finally {
        executor.shutdownNow()
    }
}

private fun BridgeClient.runtimeEvidenceRequest(
    scope: BridgeRequestScope,
    packageName: String,
    method: String,
    params: JsonObject = JsonObject(emptyMap()),
): JsonObject? = runCatching {
    runBlocking {
        requestInScope(
            scope = scope,
            packageName = packageName,
            method = method,
            params = params,
            readTimeoutMillis = RUNTIME_EVIDENCE_BRIDGE_TIMEOUT_MILLIS,
        )
    }
}.getOrNull()

internal fun <T> Future<T>.getBefore(deadlineNanos: Long): T? {
    // ADB may have consumed the budget while this request was already complete.
    val remainingNanos = (deadlineNanos - System.nanoTime()).coerceAtLeast(0L)
    return runCatching { get(remainingNanos, TimeUnit.NANOSECONDS) }
        .onFailure { failure ->
            cancel(true)
            if (failure is InterruptedException) throw failure
        }
        .getOrNull()
}

private class ScreenObservation(
    private val focusKnown: Boolean,
    val snapshot: JsonObject?,
) {
    /** Null when a system dialog may cover the app but the lookup that would show it failed. */
    fun fingerprint(): String? = snapshot.stringValue("fingerprint")?.takeIf { it.isNotBlank() }
        ?: snapshot.computedFingerprint().takeIf { focusKnown || snapshot.stringValue("systemUiKind") != null }
}

// Must use the same inputs as the preview, which computes the fingerprint saved with a screen.
private fun JsonObject?.computedFingerprint(): String? = SnapshotFingerprint.fromCapture(
    activityName = stringValue("activity") ?: (this?.get("inspection") as? JsonObject).stringValue("activity"),
    orientation = stringValue("orientation"),
    widthPx = stringValue("widthPx")?.toIntOrNull(),
    heightPx = stringValue("heightPx")?.toIntOrNull(),
    densityDpi = stringValue("densityDpi")?.toIntOrNull(),
    windowMode = stringValue("windowMode"),
    systemUiKind = stringValue("systemUiKind"),
)

private fun JsonObject?.stringValue(name: String): String? = this
    ?.get(name)
    ?.jsonPrimitive
    ?.contentOrNull

private fun BridgeRequestScope.deviceSerial(): String = requireNotNull(selectedDeviceSerial)
