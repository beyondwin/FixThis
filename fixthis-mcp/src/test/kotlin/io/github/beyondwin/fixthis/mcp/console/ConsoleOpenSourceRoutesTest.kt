package io.github.beyondwin.fixthis.mcp.console

import io.github.beyondwin.fixthis.compose.core.model.FixThisRect
import io.github.beyondwin.fixthis.compose.core.model.SelectionConfidence
import io.github.beyondwin.fixthis.compose.core.model.SourceCandidate
import io.github.beyondwin.fixthis.compose.core.model.SourceLocationRef
import io.github.beyondwin.fixthis.mcp.fixtures.ConsoleHttpTestClient
import io.github.beyondwin.fixthis.mcp.fixtures.ConsoleRouteTestFixtures.newConsoleSessionFixture
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDto
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationTargetDto
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotDto
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ConsoleOpenSourceRoutesTest {
    private val path = "/api/open-source"
    private val candidate = SourceCandidate(
        file = "src/Button.kt",
        repoFile = "app/src/Button.kt",
        line = 5,
        score = 1.0,
        confidence = SelectionConfidence.LOW,
        callSites = listOf(SourceLocationRef("src/Login screen.kt", 17)),
    )

    @Test
    fun requiresASavedSourceSelection() {
        newConsoleSessionFixture().use { fixture ->
            assertEquals(400, fixture.client.postJson(path, "{}").statusCode)
            val anonymous = ConsoleHttpTestClient(fixture.server.url, includeConsoleToken = false)
            assertEquals(403, anonymous.postJson(path, "{}").statusCode)
        }
    }

    @Test
    fun opensExactlyTheSelectedLocationAndRejectsStaleChoices() = withRoot { root ->
        val definition = root.resolve("app/src/Button.kt").apply {
            parentFile.mkdirs()
            createNewFile()
        }
        val call = root.resolve("app/src/Login screen.kt").apply { createNewFile() }
        newConsoleSessionFixture(projectRoot = root.path).use { fixture ->
            val session = fixture.service.openSession(null, newSession = true)
            fixture.store.addScreen(session.sessionId, SnapshotDto("screen", 1L, displayName = "Login"))
            val item = fixture.store.addItem(
                session.sessionId,
                AnnotationDto(
                    itemId = "pending",
                    screenId = "screen",
                    createdAtEpochMillis = 1,
                    updatedAtEpochMillis = 1,
                    target = AnnotationTargetDto.Area(FixThisRect(1f, 1f, 2f, 2f)),
                    comment = "Check padding",
                    sourceCandidates = listOf(candidate),
                ),
            )
            val calls = mutableListOf<Pair<File, Int?>>()
            val route = OpenSourceRoutes(fixture.service) { file, line ->
                calls.add(file to line)
                calls.size <= 2
            }
            val server = FeedbackConsoleServer(routes = listOf(route))
            try {
                val client = ConsoleHttpTestClient(server.start())
                val ids = """"sessionId":"${session.sessionId}","itemId":"${item.itemId}","candidateIndex":0"""
                val source = """{$ids,"expectedFile":"app/src/Button.kt","expectedLine":5}"""
                val site = """{$ids,"callSiteIndex":0,"expectedFile":"src/Login screen.kt","expectedLine":17}"""
                assertEquals(200, client.postJson(path, source).statusCode)
                assertEquals(200, client.postJson(path, site).statusCode)
                assertEquals(409, client.postJson(path, site.replace("17}", "18}")).statusCode)
                assertEquals(409, client.postJson(path, source.replace("Button.kt", "Other.kt")).statusCode)
                assertEquals(409, client.postJson(path, site.replace("Index\":0", "Index\":-1")).statusCode)
                assertEquals(404, client.postJson(path, site.replace(session.sessionId, "missing")).statusCode)
                assertEquals(listOf(definition to 5, call to 17), calls.toList())
                assertEquals(503, client.postJson(path, site).statusCode)
                call.delete()
                assertEquals(422, client.postJson(path, site).statusCode)
                assertEquals(3, calls.size)
                assertEquals(item, fixture.service.getSession(session.sessionId).items.single())
            } finally {
                server.stop()
            }
        }
    }

    @Test
    fun rejectsAmbiguousFilesAndNonProjectSources() = withRoot { root ->
        val file = root.resolve("src/Login.kt").apply {
            parentFile.mkdirs()
            createNewFile()
        }
        root.resolve("app/src/Login.kt").apply {
            parentFile.mkdirs()
            createNewFile()
        }
        assertNull(resolveStudioSource(root, candidate, "src/Login.kt"))
        root.resolve("other.txt").createNewFile()
        listOf("../src/Login.kt", "src/../src/Login.kt", "other.txt", "missing.kt", file.path).forEach {
            assertNull(resolveStudioSource(root, candidate.copy(repoFile = it), null))
        }
        if (File.separatorChar == '/') {
            Files.createSymbolicLink(root.resolve("link.kt").toPath(), file.toPath())
            assertNull(resolveStudioSource(root, candidate.copy(repoFile = "link.kt"), null))
        }
    }

    @Test
    fun keepsSpacesInOneArgumentAndOmitsAbsentLine() {
        val studio = File("Android Studio/studio").absoluteFile
        val file = File("src/Login screen.kt").absoluteFile
        assertEquals(listOf(studio.path, "--line", "17", file.path), studioCommand(studio, file, 17))
        assertEquals(listOf(studio.path, file.path), studioCommand(studio, file, null))
    }

    private fun withRoot(block: (File) -> Unit) {
        val root = Files.createTempDirectory("studio source").toFile().canonicalFile
        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }
}
