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
    val scope = runtimeEvidenceScope(deviceSerial)
    return AndroidRuntimeEvidenceCollector(scope.adb, scope.deviceSerial()).collect(
        packageName = packageName,
        kind = kind,
        screenCapturedAtEpochMillis = screenCapturedAtEpochMillis,
    )
}

private fun BridgeClient.runtimeEvidenceScope(deviceSerial: String?): BridgeRequestScope {
    val scope = runtimeEvidenceRequestScope(deviceSerial)
    if (scope.selectedDeviceSerial != null) return scope
    val serial = scope.adb.devices().single { it.state == "device" }.serial
    return BridgeRequestScope(selectedDeviceSerial = serial, adb = scope.adb.forDevice(serial))
}

private fun BridgeClient.runtimeEvidenceBridgeContext(
    scope: BridgeRequestScope,
    packageName: String,
): CliRuntimeEvidenceContext {
    val executor = Executors.newFixedThreadPool(2) { task ->
        thread(start = false, isDaemon = true, name = "fixthis-runtime-evidence-bridge", block = task::run)
    }
    return try {
        val statusRequest = executor.submit<JsonObject?> {
            runtimeEvidenceRequest(scope, packageName, "status")
        }
        val snapshotRequest = executor.submit<JsonObject?> {
            // The preview sends the focused window too; without it a permission dialog changes the fingerprint.
            runtimeEvidenceRequest(scope, packageName, "captureScreenSnapshot", scope.screenSnapshotParams())
        }
        val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(RUNTIME_EVIDENCE_ENRICHMENT_DEADLINE_MILLIS)
        // The bridge and ADB reads are independent and share this capture's device scope.
        val adbContext = AndroidRuntimeEvidenceCollector(scope.adb, scope.deviceSerial()).context(packageName)
        val status = statusRequest.getBefore(deadlineNanos)
        val snapshot = snapshotRequest.getBefore(deadlineNanos)
        adbContext.copy(
            installEpochMillis = status.stringValue("installEpochMillis")?.toLongOrNull() ?: adbContext.installEpochMillis,
            currentActivity = status.stringValue("activity") ?: snapshot.stringValue("activity"),
            bridgeProtocolVersion = status.stringValue("bridgeProtocolVersion"),
            currentScreenFingerprint = snapshot.screenFingerprint(),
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

// Must use the same inputs as the preview, which computes the fingerprint saved with a screen.
private fun JsonObject?.screenFingerprint(): String? = stringValue("fingerprint")?.takeIf { it.isNotBlank() }
    ?: SnapshotFingerprint.fromCapture(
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
