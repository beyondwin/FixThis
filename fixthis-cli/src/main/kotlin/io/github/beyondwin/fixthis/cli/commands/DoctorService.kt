package io.github.beyondwin.fixthis.cli.commands

import io.github.beyondwin.fixthis.cli.Adb
import io.github.beyondwin.fixthis.cli.AdbDevice
import io.github.beyondwin.fixthis.cli.BridgeClient
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

internal interface DoctorEnvironment {
    fun requireAndroidProject(root: File)
    fun resolvePackageName(root: File, packageName: String?): String
    fun listDevices(root: File): List<AdbDevice>
    fun readSourceIndex(root: File, packageName: String): JsonObject = JsonObject(emptyMap())
    fun requestStatus(root: File, packageName: String): JsonObject
}

internal class RealDoctorEnvironment : DoctorEnvironment {
    override fun requireAndroidProject(root: File) {
        require(root.resolve("settings.gradle.kts").exists() || root.resolve("settings.gradle").exists()) {
            "settings.gradle(.kts) was not found"
        }
    }

    override fun resolvePackageName(root: File, packageName: String?): String = BridgeClient(adb = Adb.forProject(root), projectRoot = root).resolvePackageName(packageName)

    override fun listDevices(root: File): List<AdbDevice> = Adb.forProject(root).devices()

    override fun readSourceIndex(root: File, packageName: String): JsonObject = runBlocking {
        BridgeClient(adb = Adb.forProject(root), projectRoot = root).readSourceIndex(packageName)
    }

    override fun requestStatus(root: File, packageName: String): JsonObject {
        val adb = Adb.forProject(root)
        val client = BridgeClient(adb = adb, projectRoot = root)
        return runBlocking {
            client.request(packageName, "status")
        }
    }
}

internal class DoctorService(
    private val environment: DoctorEnvironment = RealDoctorEnvironment(),
) {
    fun run(packageName: String?, projectRoot: File): DoctorReport {
        val root = projectRoot.canonicalFile
        var sourceIndex: String? = null
        var resolvedPackage: String? = null
        val checks = mutableListOf<DoctorCheckResult>()

        fun check(name: String, label: String, fix: String, block: () -> Unit) {
            runCatching(block).fold(
                onSuccess = {
                    checks += DoctorCheckResult(name = name, label = label, ok = true)
                },
                onFailure = { error ->
                    checks += DoctorCheckResult(
                        name = name,
                        label = label,
                        ok = false,
                        message = error.message,
                        fix = fix,
                        readiness = readinessForDoctorCheck(name, error.message, fix),
                    )
                },
            )
        }

        check(
            name = "android_project_found",
            label = "Android project found",
            fix = "Run from an Android repository root or pass --project-dir.",
        ) {
            environment.requireAndroidProject(root)
        }
        check(
            name = "fixthis_project_metadata_found",
            label = "FixThis project metadata found",
            fix = "Run `./gradlew fixthisSetup` or pass --package <applicationId>.",
        ) {
            resolvedPackage = environment.resolvePackageName(root, packageName)
        }
        check(
            name = "adb_found",
            label = "ADB found",
            fix = "Install Android SDK platform-tools or set ANDROID_HOME.",
        ) {
            environment.listDevices(root)
        }
        check(
            name = "device_connected",
            label = "device connected",
            fix = "Start an emulator or connect a device, then run `adb devices`.",
        ) {
            require(hasConnectedAndroidDevice(environment.listDevices(root))) {
                "No connected Android device or emulator found"
            }
        }
        check(
            name = "sidekick_session_found",
            label = "sidekick session found",
            fix = "Build and run the debug app with FixThis sidekick installed.",
        ) {
            val pkg = resolvedPackage ?: environment.resolvePackageName(root, packageName)
            val status = environment.requestStatus(root, pkg)
            sourceIndex = when (status["sourceIndexAvailable"]?.jsonPrimitive?.booleanOrNull) {
                true -> "available"
                false -> diagnoseIndex(root, pkg)
                null -> null
            }
        }

        return DoctorReport(packageName = resolvedPackage, checks = checks, sourceIndex = sourceIndex)
    }

    private fun diagnoseIndex(root: File, pkg: String): String = runCatching {
        val result = environment.readSourceIndex(root, pkg)
        val error = result["sourceIndexError"]?.jsonPrimitive?.contentOrNull
        when {
            result["sourceIndexAvailable"]?.jsonPrimitive?.booleanOrNull == true -> "available"
            error == null -> "missing"
            error.startsWith("Source index asset exceeds ") -> "oversized"
            else -> "invalid"
        }
    }.getOrDefault("unavailable")
}
