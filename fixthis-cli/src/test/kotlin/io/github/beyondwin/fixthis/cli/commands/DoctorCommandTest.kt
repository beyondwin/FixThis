package io.github.beyondwin.fixthis.cli.commands

import com.github.ajalt.clikt.core.parse
import io.github.beyondwin.fixthis.cli.AdbDevice
import io.github.beyondwin.fixthis.cli.readiness.FirstRunReadinessCatalog
import io.github.beyondwin.fixthis.cli.readiness.FirstRunReadinessState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoctorCommandTest {
    @Test
    fun optionalSourceIndexDiagnosesMissingInvalidAndOversizedWithoutLeakingParserOutput() {
        for ((error, state) in listOf(null to "missing", "invalid raw input" to "invalid", "Source index asset exceeds 4194304 bytes" to "oversized")) {
            val environment = object : DoctorEnvironment {
                override fun requireAndroidProject(root: java.io.File) = Unit
                override fun resolvePackageName(root: java.io.File, packageName: String?) = "sample"
                override fun listDevices(root: java.io.File) = listOf(AdbDevice("emulator-5554", "device"))
                override fun requestStatus(root: java.io.File, packageName: String) = Json.parseToJsonElement("""{"sourceIndexAvailable":false}""").jsonObject
                override fun readSourceIndex(root: java.io.File, packageName: String) = Json.parseToJsonElement(if (error == null) "{}" else """{"sourceIndexError":"$error"}""").jsonObject
            }
            val report = DoctorService(environment).run("sample", java.io.File("."))
            val json = renderDoctorJsonReport(report)
            assertTrue(report.ok)
            assertEquals(state, Json.parseToJsonElement(json).jsonObject["sourceIndex"]?.jsonPrimitive?.content)
            assertFalse(json.contains("raw input"))
        }
    }

    @Test
    fun doctorServiceReturnsSameReportShapeAsDoctorJsonRenderer() {
        val service = DoctorService(
            environment = object : DoctorEnvironment {
                override fun requireAndroidProject(root: java.io.File) = Unit
                override fun resolvePackageName(root: java.io.File, packageName: String?) = "com.example.agent"
                override fun listDevices(root: java.io.File) = listOf(AdbDevice("emulator-5554", "device"))
                override fun requestStatus(root: java.io.File, packageName: String) = Json.parseToJsonElement("{}").jsonObject
            },
        )

        val report = service.run(
            packageName = null,
            projectRoot = java.nio.file.Files.createTempDirectory("fixthis-doctor-service").toFile(),
        )
        val json = Json.parseToJsonElement(renderDoctorJsonReport(report)).jsonObject

        assertEquals("true", json.getValue("ok").jsonPrimitive.content)
        assertEquals("com.example.agent", json.getValue("packageName").jsonPrimitive.content)
        assertEquals("READY", json.getValue("readiness").jsonObject.getValue("state").jsonPrimitive.content)
        assertEquals(5, json.getValue("checks").jsonArray.size)
    }

    @Test
    fun connectedDeviceCheckRequiresReadyDevice() {
        assertFalse(
            hasConnectedAndroidDevice(
                listOf(
                    AdbDevice("emulator-5554", "offline"),
                    AdbDevice("R5CT", "unauthorized"),
                ),
            ),
        )
        assertTrue(
            hasConnectedAndroidDevice(
                listOf(
                    AdbDevice("emulator-5554", "offline"),
                    AdbDevice("R5CT", "device"),
                ),
            ),
        )
    }

    @Test
    fun doctorJsonReportIncludesStableStatusAndFixFields() {
        val report = renderDoctorJsonReport(
            DoctorReport(
                packageName = "com.example.agent",
                checks = listOf(
                    DoctorCheckResult(
                        name = "android_project_found",
                        label = "Android project found",
                        ok = true,
                    ),
                    DoctorCheckResult(
                        name = "device_connected",
                        label = "device connected",
                        ok = false,
                        message = "No connected Android device or emulator found",
                        fix = "Start an emulator or connect a device, then run `adb devices`.",
                        readiness = FirstRunReadinessCatalog.deviceBlocked(
                            cause = "No connected Android device or emulator found",
                            fix = "Start an emulator or connect a device, then run `adb devices`.",
                        ),
                    ),
                ),
            ),
        )

        val root = Json.parseToJsonElement(report).jsonObject
        assertEquals("1.0", root.getValue("schemaVersion").jsonPrimitive.content)
        assertEquals("com.example.agent", root.getValue("packageName").jsonPrimitive.content)
        assertEquals("false", root.getValue("ok").jsonPrimitive.content)
        val failed = root.getValue("checks").jsonArray[1].jsonObject
        assertEquals("device_connected", failed.getValue("name").jsonPrimitive.content)
        assertEquals("fail", failed.getValue("status").jsonPrimitive.content)
        assertTrue(failed.getValue("fix").jsonPrimitive.content.contains("adb devices"))
        val readiness = failed.getValue("readiness").jsonObject
        assertEquals("DEVICE_BLOCKED", readiness.getValue("state").jsonPrimitive.content)
        assertTrue(readiness.getValue("nextAction").jsonPrimitive.content.contains("emulator"))
    }

    @Test
    fun doctorJsonReportCarriesTopLevelReadinessAndNextAction() {
        val report = renderDoctorJsonReport(
            DoctorReport(
                packageName = "com.example",
                checks = listOf(
                    DoctorCheckResult(
                        name = "android_project_found",
                        label = "Android project",
                        ok = true,
                    ),
                    DoctorCheckResult(
                        name = "device_connected",
                        label = "Device connected",
                        ok = false,
                        message = "No ready Android device or emulator is connected.",
                        fix = "Start an emulator.",
                        readiness = FirstRunReadinessCatalog.deviceBlocked(
                            cause = "No ready Android device or emulator is connected.",
                            fix = "Start an emulator.",
                        ),
                    ),
                ),
            ),
        )

        val obj = Json.parseToJsonElement(report).jsonObject
        assertEquals("false", obj.getValue("ok").jsonPrimitive.content)
        assertEquals("Start an emulator.", obj.getValue("nextAction").jsonPrimitive.content)
        assertEquals(
            "DEVICE_BLOCKED",
            obj.getValue("readiness").jsonObject.getValue("state").jsonPrimitive.content,
        )
    }

    @Test
    fun doctorMapsNoDeviceToDeviceBlockedReadiness() {
        val readiness = readinessForDoctorCheck(
            name = "device_connected",
            message = "No connected Android device or emulator found",
            fix = "Start an emulator or connect a device, then run `adb devices`.",
        )

        assertEquals(FirstRunReadinessState.DEVICE_BLOCKED, readiness.state)
        assertTrue(readiness.nextAction.contains("emulator"))
    }

    @Test
    fun doctorDeviceBlockedNextActionMatchesFirstHandoffRecoveryWording() {
        val readiness = readinessForDoctorCheck(
            name = "device_connected",
            message = "No connected Android device or emulator found",
            fix = "Start an emulator or connect a device, then run `adb devices`.",
        )

        assertEquals(FirstRunReadinessState.DEVICE_BLOCKED, readiness.state)
        assertEquals(
            "Start an emulator or connect a device, then run `adb devices`.",
            readiness.nextAction,
        )
        assertEquals(readiness.fix, readiness.nextAction)
    }

    @Test
    fun doctorMapsAmbiguousPackageToConfigRecoverable() {
        val readiness = readinessForDoctorCheck(
            name = "fixthis_project_metadata_found",
            message = "Multiple Android applicationId values found in Gradle build files: a, b. " +
                "Pass --package explicitly.",
            fix = "Run `./gradlew fixthisSetup` or pass --package <applicationId>.",
        )

        assertEquals(FirstRunReadinessState.CONFIG_RECOVERABLE, readiness.state)
        assertTrue(readiness.nextAction.contains("--dry-run"))
    }

    @Test
    fun doctorClassifiesSidekickRunAsDeniedAsUnsupportedBuild() {
        val readiness = readinessForDoctorCheck(
            name = "sidekick_session_found",
            message = "run-as: package not debuggable: permission denied",
            fix = "Build and run the debug app with FixThis sidekick installed.",
        )

        assertEquals(FirstRunReadinessState.UNSUPPORTED_BUILD, readiness.state)
    }

    @Test
    fun doctorPreservesRawErrorWhenSidekickClassificationFallsBackToNeedsAppLaunch() {
        val raw = "Bridge: handshake aborted at unexpected_eof (code=7)"
        val readiness = readinessForDoctorCheck(
            name = "sidekick_session_found",
            message = raw,
            fix = "Launch the debug app and retry.",
        )

        assertEquals(FirstRunReadinessState.NEEDS_APP_LAUNCH, readiness.state)
        assertEquals(raw, readiness.details["rawError"])
    }

    @Test
    fun doctorTextOutputIncludesFixHintAfterFail() {
        val out = java.io.ByteArrayOutputStream()
        val oldOut = System.out
        System.setOut(java.io.PrintStream(out))
        try {
            val cmd = DoctorCommand()
            try {
                cmd.parse(arrayOf("--project-dir", java.nio.file.Files.createTempDirectory("fxt").toFile().absolutePath))
            } catch (_: Throwable) {
                // doctor exits non-zero on missing project; we just want stdout
            }
        } finally {
            System.setOut(oldOut)
        }
        val text = out.toString()
        assertTrue(
            "Expected fix-hint format in text output, got:\n$text",
            text.lines().any { it.trimStart().startsWith("↳ fix:") },
        )
    }
}
