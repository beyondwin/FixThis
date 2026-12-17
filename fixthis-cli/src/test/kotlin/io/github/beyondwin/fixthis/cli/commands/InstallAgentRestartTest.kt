package io.github.beyondwin.fixthis.cli.commands

import com.github.ajalt.clikt.core.parse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream

class InstallAgentRestartTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun installAgentJsonModeRequiresRestartWhenOnlyCursorConfigIsWritten() {
        val tempProject = temporaryFolder.newFolder("cursor-android").also { setupFakeAndroidProject(it) }
        val out = ByteArrayOutputStream()
        val oldOut = System.out
        System.setOut(PrintStream(out))
        try {
            withUserHome(temporaryFolder.newFolder("cursor-home")) {
                InstallAgentCommand().parse(
                    arrayOf(
                        "--project-dir",
                        tempProject.absolutePath,
                        "--package",
                        "com.example.app",
                        "--target",
                        "cursor",
                        "--json",
                        "--skip-gradle-plugin",
                    ),
                )
            }
        } catch (_: Throwable) { /* readiness may be non-zero here */ } finally {
            System.setOut(oldOut)
        }
        val rendered = out.toString().lines().lastOrNull { it.trim().startsWith("{") }
        assertTrue("expected a JSON report, got:\n$out", rendered != null)
        val obj = Json.parseToJsonElement(rendered!!).jsonObject
        assertTrue(
            "expected cursor in applied[]",
            obj.getValue("applied").jsonArray.any {
                it.jsonObject.getValue("target").jsonPrimitive.content == "cursor"
            },
        )
        assertEquals("true", obj.getValue("restartRequired").jsonPrimitive.content)
    }

    private fun setupFakeAndroidProject(root: File) {
        File(root, "settings.gradle.kts").writeText("""include(":app")""")
        val app = File(root, "app").apply { mkdirs() }
        File(app, "build.gradle.kts").writeText(
            """android { defaultConfig { applicationId = "com.example.app" } }""",
        )
    }

    private fun <T> withUserHome(userHome: File, block: () -> T): T {
        val original = System.getProperty("user.home")
        System.setProperty("user.home", userHome.absolutePath)
        return try {
            block()
        } finally {
            if (original == null) System.clearProperty("user.home") else System.setProperty("user.home", original)
        }
    }
}
