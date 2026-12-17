package io.github.beyondwin.fixthis.mcp.session.bridge

import io.github.beyondwin.fixthis.cli.AdbDevice
import io.github.beyondwin.fixthis.mcp.session.dto.FeedbackNavigationRequest
import kotlinx.serialization.json.JsonObject
import java.io.File

interface PackageResolver {
    fun resolvePackageName(packageOverride: String?): String
}

interface DeviceBridge {
    fun devices(): List<AdbDevice> = emptyList()
    fun selectedDeviceSerial(): String? = null
    fun selectDevice(serial: String) = Unit
    fun disconnectDevice() = Unit
}

interface AppRuntimeBridge {
    fun launchApp(packageName: String) = Unit
}

interface ScreenBridge {
    suspend fun status(packageName: String): JsonObject
    suspend fun heartbeat(packageName: String): JsonObject = status(packageName)
    suspend fun inspectCurrentScreen(packageName: String): JsonObject
    suspend fun verifyUiChange(packageName: String, expectedText: String, role: String?): JsonObject
    suspend fun captureScreenSnapshot(
        packageName: String,
        sessionId: String? = null,
        screenId: String? = null,
        destinationDirectory: File? = null,
    ): JsonObject
}

interface NavigationBridge {
    suspend fun performNavigation(
        packageName: String,
        request: FeedbackNavigationRequest,
    ): JsonObject = error("FixThis bridge does not support navigation")
}

interface SourceIndexBridge {
    suspend fun readSourceIndex(packageName: String): JsonObject = JsonObject(emptyMap())
}

interface FixThisBridge :
    PackageResolver,
    DeviceBridge,
    AppRuntimeBridge,
    ScreenBridge,
    NavigationBridge,
    SourceIndexBridge
