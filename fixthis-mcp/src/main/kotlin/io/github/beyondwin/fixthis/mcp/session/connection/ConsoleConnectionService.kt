package io.github.beyondwin.fixthis.mcp.session.connection

import io.github.beyondwin.fixthis.cli.AdbDevice
import io.github.beyondwin.fixthis.cli.readiness.FirstRunReadinessCatalog
import io.github.beyondwin.fixthis.cli.readiness.classifyBridgeFailure
import io.github.beyondwin.fixthis.mcp.console.ConsoleAvailabilitySignals
import io.github.beyondwin.fixthis.mcp.console.ConsoleConnectionAction
import io.github.beyondwin.fixthis.mcp.console.ConsoleConnectionDetails
import io.github.beyondwin.fixthis.mcp.console.ConsoleConnectionState
import io.github.beyondwin.fixthis.mcp.console.ConsoleConnectionStatus
import io.github.beyondwin.fixthis.mcp.console.toConnectionDevice
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionException
import io.github.beyondwin.fixthis.mcp.tools.FixThisBridge
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

internal class ConsoleConnectionService(
    private val bridge: FixThisBridge,
) {
    fun devices(): List<AdbDevice> = bridge.devices()

    fun selectedDeviceSerial(): String? = bridge.selectedDeviceSerial()

    fun selectDevice(serial: String) {
        val selectedSerial = serial.trim()
        require(selectedSerial.isNotBlank()) { "Device serial must not be blank" }
        val device = devices().firstOrNull { it.serial == selectedSerial }
            ?: throw FeedbackSessionException("DEVICE_NOT_AVAILABLE: Android device is not connected: $selectedSerial")
        if (device.state != "device") {
            throw FeedbackSessionException("DEVICE_NOT_AVAILABLE: Android device is not ready: $selectedSerial (${device.state})")
        }
        bridge.selectDevice(selectedSerial)
    }

    fun disconnectDevice() = bridge.disconnectDevice()

    suspend fun connectionStatus(session: SessionDto): ConsoleConnectionStatus {
        val selectedSerial = bridge.selectedDeviceSerial()
        val devices = try {
            devices()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            val raw = error.message ?: error::class.java.simpleName
            return ConsoleConnectionStatus(
                state = ConsoleConnectionState.CHECK_PHONE,
                headline = "ADB is not available",
                message = "Install Android SDK platform-tools or set ANDROID_HOME, then try again.",
                primaryAction = ConsoleConnectionAction.TRY_AGAIN,
                packageName = session.packageName,
                readiness = FirstRunReadinessCatalog.envBlocker(
                    cause = "ADB could not list Android devices.",
                    fix = "Install Android SDK platform-tools or fix `adb devices`.",
                    details = mapOf("rawError" to raw),
                ),
                details = ConsoleConnectionDetails(
                    deviceState = "unknown",
                    bridgeState = "not checked",
                    rawError = raw,
                ),
            )
        }
        val readyDevices = devices.filter { it.state == "device" }
        val selectedDevice = devices.firstOrNull { it.serial == selectedSerial }
        val connectionDevices = devices.map { it.toConnectionDevice(selectedSerial) }

        if (readyDevices.isEmpty()) {
            val unavailable = selectedDevice ?: devices.firstOrNull()
            return ConsoleConnectionStatus(
                state = ConsoleConnectionState.CHECK_PHONE,
                headline = "Check your phone",
                message = "Unlock your phone or allow debugging, then try again.",
                primaryAction = ConsoleConnectionAction.TRY_AGAIN,
                selectedDevice = unavailable?.toConnectionDevice(selectedSerial),
                devices = connectionDevices,
                packageName = session.packageName,
                readiness = FirstRunReadinessCatalog.deviceBlocked(
                    cause = "No ready Android device or emulator is connected.",
                    fix = "Start an emulator or connect and authorize a device.",
                    details = mapOf("deviceState" to (unavailable?.state ?: "none")),
                ),
                details = ConsoleConnectionDetails(
                    deviceState = unavailable?.state ?: "none",
                    bridgeState = "not checked",
                ),
            )
        }

        if (selectedSerial == null) {
            return if (readyDevices.size == 1) {
                ConsoleConnectionStatus(
                    state = ConsoleConnectionState.WELCOME,
                    headline = "Connect to your app",
                    message = "We'll find your phone and open the app for you.",
                    primaryAction = ConsoleConnectionAction.START,
                    devices = connectionDevices,
                    packageName = session.packageName,
                    readiness = FirstRunReadinessCatalog.needsAppLaunch(
                        cause = "A device is ready; start the debug app to connect FixThis.",
                    ),
                    details = ConsoleConnectionDetails(deviceState = "device", bridgeState = "not checked"),
                )
            } else {
                ConsoleConnectionStatus(
                    state = ConsoleConnectionState.CHOOSE_DEVICE,
                    headline = "Choose a device",
                    message = "More than one device is connected.",
                    primaryAction = ConsoleConnectionAction.CHOOSE_DEVICE,
                    devices = connectionDevices,
                    packageName = session.packageName,
                    readiness = FirstRunReadinessCatalog.deviceBlocked(
                        cause = "More than one ready Android device is connected.",
                        fix = "Choose a device in the feedback console.",
                        details = mapOf("readyDeviceCount" to readyDevices.size.toString()),
                    ),
                    details = ConsoleConnectionDetails(deviceState = "multiple", bridgeState = "not checked"),
                )
            }
        }

        if (selectedDevice == null || selectedDevice.state != "device") {
            return ConsoleConnectionStatus(
                state = ConsoleConnectionState.CHECK_PHONE,
                headline = "Check your phone",
                message = "Unlock your phone or allow debugging, then try again.",
                primaryAction = ConsoleConnectionAction.TRY_AGAIN,
                selectedDevice = selectedDevice?.toConnectionDevice(selectedSerial),
                devices = connectionDevices,
                packageName = session.packageName,
                readiness = FirstRunReadinessCatalog.deviceBlocked(
                    cause = "The selected Android device is not ready.",
                    fix = "Select a connected device or fix `adb devices`.",
                    details = mapOf("deviceState" to (selectedDevice?.state ?: "missing")),
                ),
                details = ConsoleConnectionDetails(deviceState = selectedDevice?.state ?: "missing", bridgeState = "not checked"),
            )
        }

        return try {
            bridge.heartbeat(session.packageName)
            val availability = readAvailabilitySignals(session.packageName)
            // A package-replaced receiver can start the bridge before any Activity exists.
            if (availability?.needsActivityLaunch() == true) {
                return ConsoleConnectionStatus(
                    state = ConsoleConnectionState.OPEN_APP,
                    headline = "Open the app",
                    message = "Open the debug app to capture its first screen.",
                    primaryAction = ConsoleConnectionAction.OPEN_APP,
                    selectedDevice = selectedDevice.toConnectionDevice(selectedSerial),
                    devices = connectionDevices,
                    packageName = session.packageName,
                    availability = availability,
                    readiness = FirstRunReadinessCatalog.needsAppLaunch(
                        cause = "The bridge is connected but no activity is open.",
                    ),
                    details = ConsoleConnectionDetails(deviceState = "device", bridgeState = "connected"),
                )
            }
            ConsoleConnectionStatus(
                state = ConsoleConnectionState.READY,
                headline = "Ready",
                message = "Your app is connected.",
                primaryAction = ConsoleConnectionAction.CAPTURE,
                selectedDevice = selectedDevice.toConnectionDevice(selectedSerial),
                devices = connectionDevices,
                packageName = session.packageName,
                canCapture = true,
                canNavigate = true,
                availability = availability,
                readiness = FirstRunReadinessCatalog.ready(
                    details = mapOf("deviceSerial" to selectedDevice.serial),
                ),
                details = ConsoleConnectionDetails(deviceState = "device", bridgeState = "connected"),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            val raw = error.message ?: error::class.java.simpleName
            val unsupported = raw.contains("not debuggable", ignoreCase = true) ||
                (
                    raw.contains("run-as", ignoreCase = true) &&
                        raw.contains("permission", ignoreCase = true)
                    )
            val readiness = classifyBridgeFailure(raw)
            ConsoleConnectionStatus(
                state = if (unsupported) ConsoleConnectionState.UNSUPPORTED_BUILD else ConsoleConnectionState.OPEN_APP,
                headline = if (unsupported) "This build cannot connect" else "Open the app",
                message = if (unsupported) {
                    "Use a debuggable build with FixThis sidekick enabled."
                } else {
                    "Your phone is connected, but the app is not open."
                },
                primaryAction = if (unsupported) ConsoleConnectionAction.TRY_AGAIN else ConsoleConnectionAction.OPEN_APP,
                selectedDevice = selectedDevice.toConnectionDevice(selectedSerial),
                devices = connectionDevices,
                packageName = session.packageName,
                readiness = readiness,
                details = ConsoleConnectionDetails(deviceState = "device", bridgeState = "failed", rawError = raw),
            )
        }
    }

    suspend fun launchAppForSession(session: SessionDto): ConsoleConnectionStatus {
        val beforeLaunch = connectionStatus(session)
        if (beforeLaunch.state != ConsoleConnectionState.WELCOME &&
            beforeLaunch.state != ConsoleConnectionState.OPEN_APP
        ) {
            return beforeLaunch
        }
        if (beforeLaunch.state == ConsoleConnectionState.WELCOME) {
            beforeLaunch.devices
                .filter { it.state == "device" }
                .singleOrNull()
                ?.let { bridge.selectDevice(it.serial) }
        }
        bridge.launchApp(session.packageName)
        return connectionStatus(session).let { afterLaunch ->
            if (afterLaunch.state == ConsoleConnectionState.WELCOME ||
                afterLaunch.state == ConsoleConnectionState.OPEN_APP
            ) {
                afterLaunch.copy(
                    state = ConsoleConnectionState.STARTING,
                    headline = "Opening app",
                    message = "We're opening the app and connecting.",
                    primaryAction = null,
                    details = afterLaunch.details.copy(bridgeState = "starting", rawError = null),
                )
            } else {
                afterLaunch
            }
        }
    }

    private suspend fun readAvailabilitySignals(packageName: String): ConsoleAvailabilitySignals? = try {
        val payload = bridge.status(packageName)
        ConsoleAvailabilitySignals(
            screenInteractive = payload.bool("screenInteractive"),
            keyguardLocked = payload.bool("keyguardLocked"),
            appForeground = payload.bool("appForeground"),
            pictureInPicture = payload.bool("pictureInPicture"),
            rootsCount = payload.int("rootsCount"),
            activity = payload.string("activity"),
        )
    } catch (error: CancellationException) {
        throw error
    } catch (_: Throwable) {
        null
    }

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}

private fun ConsoleAvailabilitySignals.needsActivityLaunch(): Boolean {
    if (screenInteractive == false || keyguardLocked == true || pictureInPicture == true) return false
    return appForeground == false && activity == null && rootsCount == 0
}
