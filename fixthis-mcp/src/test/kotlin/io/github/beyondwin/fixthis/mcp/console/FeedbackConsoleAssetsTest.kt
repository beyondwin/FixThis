package io.github.beyondwin.fixthis.mcp.console

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedbackConsoleAssetsTest {
    private val tempDir: File = Files.createTempDirectory("assets-cfg").toFile()

    @AfterTest
    fun cleanup() {
        tempDir.deleteRecursively()
    }

    private class CountingShaResolver(private val value: String?) : () -> String? {
        var calls: Int = 0
            private set

        override fun invoke(): String? {
            calls += 1
            return value
        }
    }

    private class ThrowingShaResolver(private val error: Throwable) : () -> String? {
        override fun invoke(): String? = throw error
    }

    private class StaticShaResolver(private val value: String?) : () -> String? {
        override fun invoke(): String? = value
    }

    private val serverBuild = ServerBuild(epochMs = 1_000_000L, commitEpochMs = 900_000L, gitSha = "f51f1a7")

    private fun consoleSourceDir(repoRoot: File = tempDir): File = File(repoRoot, "fixthis-mcp/src/main/console").apply {
        mkdirs()
        File(this, "index.html").writeText("<html><body><!-- FIXTHIS_SCRIPT --></body></html>")
        File(this, "styles.css").writeText("")
        File(this, "app.js").writeText("")
    }

    private fun kotlinSource(module: String, modifiedAt: Long) = File(tempDir, "$module/src/main/kotlin/Example.kt").apply {
        parentFile.mkdirs()
        writeText("class Example")
        setLastModified(modifiedAt)
    }

    @Test
    fun packagedPageMatchesTheServerThatServesIt() {
        val resolver = CountingShaResolver(value = "abcdef1")
        val assets = FeedbackConsoleAssets(shaResolver = resolver, serverBuild = serverBuild)

        val html = assets.buildIndexHtml(consoleAssetsDir = null)

        assertContains(html, """{"buildEpochMs":1000000,"serverCommitEpochMs":900000,"gitSha":"f51f1a7"}""")
        assertEquals(0, resolver.calls, "a packaged page must not read the git state of the working folder")
    }

    @Test
    fun sourcePageExpectsTheNewestServerSource() {
        val consoleDir = consoleSourceDir()
        kotlinSource("fixthis-mcp", modifiedAt = 2_000_000L)
        kotlinSource("fixthis-compose-core", modifiedAt = 3_000_000L)
        kotlinSource("fixthis-compose-sidekick", modifiedAt = 9_000_000L)
        val assets = FeedbackConsoleAssets(shaResolver = StaticShaResolver("abcdef1"), serverBuild = serverBuild)

        val html = assets.buildIndexHtml(consoleDir)

        assertContains(html, """{"buildEpochMs":3000000,"serverCommitEpochMs":900000,"gitSha":"abcdef1"}""")
    }

    @Test
    fun sourcePageKeepsTheServerEpochWhenSourcesAreOlder() {
        val consoleDir = consoleSourceDir()
        kotlinSource("fixthis-cli", modifiedAt = 500_000L)
        val assets = FeedbackConsoleAssets(shaResolver = StaticShaResolver("abcdef1"), serverBuild = serverBuild)

        assertContains(assets.buildIndexHtml(consoleDir), "\"buildEpochMs\":1000000,")
    }

    @Test
    fun sourcePageKeepsTheServerEpochWhenTheServerStampedItsCommitTime() {
        val consoleDir = consoleSourceDir()
        kotlinSource("fixthis-mcp", modifiedAt = 2_000_000L)
        val testedBuild = serverBuild.copy(epochMs = 900_000L)
        val assets = FeedbackConsoleAssets(shaResolver = StaticShaResolver("abcdef1"), serverBuild = testedBuild)

        assertContains(assets.buildIndexHtml(consoleDir), "\"buildEpochMs\":900000,")
    }

    @Test
    fun consoleFolderOutsideTheRepositoryLayoutHasNoSourceEpoch() {
        kotlinSource("fixthis-mcp", modifiedAt = 2_000_000L)
        val copied = File(tempDir, "copied-console").apply { mkdirs() }

        assertEquals(null, FeedbackConsoleAssets.newestServerSourceEpochMs(copied))
        assertEquals(2_000_000L, FeedbackConsoleAssets.newestServerSourceEpochMs(consoleSourceDir()))
    }

    @Test
    fun sourcePageResolvesRuntimeShaOnlyOnce() {
        val consoleDir = consoleSourceDir()
        val resolver = CountingShaResolver(value = "abcdef1")
        val assets = FeedbackConsoleAssets(shaResolver = resolver, serverBuild = serverBuild)
        repeat(5) { assets.buildIndexHtml(consoleDir) }
        assertEquals(1, resolver.calls)
    }

    @Test
    fun sourcePageFallsBackWhenGitMissing() {
        val errors = StringBuilder()
        val assets = FeedbackConsoleAssets(
            shaResolver = ThrowingShaResolver(IOException("git not found")),
            serverBuild = serverBuild,
            errSink = { errors.appendLine(it) },
        )
        val html = assets.buildIndexHtml(consoleSourceDir())
        assertContains(html, "\"gitSha\":\"unknown\"")
        assertContains(errors.toString(), "git not found")
    }

    @Test
    fun shaResolverRejectsNonHexOutput() {
        val resolver = StaticShaResolver(value = "fatal: not a git repo")
        val assets = FeedbackConsoleAssets(shaResolver = resolver, serverBuild = serverBuild)
        val html = assets.buildIndexHtml(consoleSourceDir())
        assertContains(html, "\"gitSha\":\"unknown\"")
    }

    @Test
    fun bundledClasspathResourcesAreCachedAfterFirstRead() {
        var reads = 0
        val assets = FeedbackConsoleAssets(
            shaResolver = StaticShaResolver(value = "abcdef1"),
            serverBuild = serverBuild,
            classpathResourceLoader = {
                reads += 1
                if (reads == 1) {
                    "cached-resource".toByteArray()
                } else {
                    throw IOException("jar was replaced while the console was running")
                }
            },
        )

        assertEquals("cached-resource", assets.resource("index.html").toString(Charsets.UTF_8))
        assertEquals("cached-resource", assets.resource("index.html").toString(Charsets.UTF_8))
        assertEquals(1, reads)
    }

    @Test
    fun packagedModeDoesNotSetDevReloadFlag() {
        val html = FeedbackConsoleAssets.html(consoleAssetsDir = null)
        assertTrue(html.contains("window.FixThisConsoleConfig"))
        assertFalse(html.contains("devReloadEnabled: true"))
    }

    @Test
    fun dirModeSetsDevReloadEnabledAndBuildHash() {
        File(tempDir, "console-build-meta.json")
            .writeText("""{"buildEpochMs":0,"gitSha":"abc1234"}""" + "\n")
        File(tempDir, "index.html").writeText(
            "<html><head><!-- FIXTHIS_STYLES --></head><body><!-- FIXTHIS_SCRIPT --></body></html>",
        )
        File(tempDir, "styles.css").writeText("")
        File(tempDir, "app.js").writeText("")
        val html = FeedbackConsoleAssets.html(tempDir)
        assertTrue(html.contains("devReloadEnabled: true"), "dir mode must set devReloadEnabled")
        assertTrue(html.contains("\"abc1234\""), "buildHash must be inlined from console-build-meta.json")
    }
}
