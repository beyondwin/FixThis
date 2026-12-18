package io.github.beyondwin.fixthis.mcp.compat

import io.github.beyondwin.fixthis.mcp.McpProtocol
import io.github.beyondwin.fixthis.mcp.console.FeedbackConsoleServer
import io.github.beyondwin.fixthis.mcp.fixtures.ConsoleHttpTestClient
import io.github.beyondwin.fixthis.mcp.session.FakeFixThisBridge
import io.github.beyondwin.fixthis.mcp.session.FeedbackSessionService
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.lifecycle.event.eventlog.EventLogReader
import io.github.beyondwin.fixthis.mcp.session.lifecycle.event.eventlog.EventLogWriter
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionPaths
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionPersistence
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionStore
import io.github.beyondwin.fixthis.mcp.tools.FixThisTools
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Reads sessions that FixThis 1.6.0 wrote to disk and compares the result with recorded output.
 * See `src/test/resources/compat/README.md` before changing anything under `compat/`.
 */
class SavedSessionCompatibilityTest {
    private val projectRoot = Files.createTempDirectory("fixthis-compat").toFile().canonicalFile

    @AfterTest
    fun deleteProject() {
        projectRoot.deleteRecursively()
    }

    @Test
    fun savedSessionsRecoverTheSameState() {
        val store = openStore()

        SESSION_IDS.forEach { sessionId ->
            val session = McpProtocol.json.encodeToJsonElement(SessionDto.serializer(), store.getSession(sessionId))
            assertMatchesRecording("session-$sessionId.json", pretty(session))
        }
        assertEquals(emptyList(), store.listSessions(includeClosed = true).skippedSessions)
    }

    @Test
    fun eventsRestoreWhatASnapshotFromTheStartLacks() {
        rewindToStart(File(copySavedSessions(), "event-replay"))

        assertSessionMatchesRecording("event-replay")
    }

    @Test
    fun eventsAfterACheckpointRestoreWhatItsSnapshotLacks() {
        val session = File(copySavedSessions(), "checkpointed")
        // Rebuild the snapshot the checkpoint was written with, from the events it archived.
        val events = File(session, "events")
        val checkpointedEvents = File(projectRoot, "checkpointed-events")
        check(events.renameTo(checkpointedEvents))
        File(checkpointedEvents, "archive").copyRecursively(events)
        rewindToStart(session)
        newStore().getSession("checkpointed")
        events.deleteRecursively()
        check(checkpointedEvents.renameTo(events))
        val snapshot = Json.parseToJsonElement(File(session, "session.json").readText()).jsonObject
        assertEquals("213000", snapshot.getValue("updatedAtEpochMillis").jsonPrimitive.content)

        assertSessionMatchesRecording("checkpointed")
    }

    @Test
    fun mcpToolsReturnTheSameFeedback() = withTools { tools ->
        READ_FEEDBACK_REQUESTS.forEach { (name, arguments) ->
            val content = runBlocking { tools.call("fixthis_read_feedback", arguments) }.getValue("content").jsonArray
            val (json, markdown) = content.map { it.jsonObject.getValue("text").jsonPrimitive.content }
            assertMatchesRecording("read-$name.json", pretty(Json.parseToJsonElement(json)))
            assertMatchesRecording("read-$name.md", markdown)
        }
        LIST_REQUESTS.forEach { (name, tool, arguments) ->
            val content = runBlocking { tools.call(tool, arguments) }.getValue("content").jsonArray
            val json = content.first().jsonObject.getValue("text").jsonPrimitive.content
            assertMatchesRecording("$name.json", pretty(Json.parseToJsonElement(json)))
        }
    }

    @Test
    fun consoleRoutesReturnTheSameSessions() {
        val server = FeedbackConsoleServer(service = openService(openStore()), port = 0)
        server.start()
        try {
            val client = ConsoleHttpTestClient(server.url)
            assertMatchesRecording("http-sessions.json", pretty(Json.parseToJsonElement(client.get("/api/sessions"))))
            assertMatchesRecording(
                "http-sessions-include-closed.json",
                pretty(Json.parseToJsonElement(client.get("/api/sessions?includeClosed=true"))),
            )
            assertMatchesRecording("http-session.json", pretty(Json.parseToJsonElement(client.get("/api/session"))))
            assertMatchesRecording("http-export.md", client.get("/api/export/markdown"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun aSessionWithoutARequiredFieldIsReportedInsteadOfLoaded() {
        val sessions = copySavedSessions()
        val file = File(sessions, "snapshot-only/session.json")
        file.writeText(file.readText().replaceFirst("\"packageName\"", "\"renamedPackageName\""))

        val listed = newStore().listSessions(includeClosed = true)

        assertTrue(listed.sessions.none { it.sessionId == "snapshot-only" })
        assertTrue(listed.skippedSessions.single().path.contains("snapshot-only"))
    }

    @Test
    fun aSessionWithoutOptionalFieldsLoadsWithDefaults() {
        val sessions = copySavedSessions()
        val file = File(sessions, "snapshot-only/session.json")
        val saved = Json.parseToJsonElement(file.readText()).jsonObject
        val item = saved.getValue("items").jsonArray.first().jsonObject.filterKeys { it in REQUIRED_ITEM_FIELDS }
        val minimal = JsonObject(
            saved.filterKeys { it in REQUIRED_SESSION_FIELDS } +
                ("items" to kotlinx.serialization.json.JsonArray(listOf(JsonObject(item)))),
        )
        file.writeText(minimal.toString())

        val session = McpProtocol.json.encodeToJsonElement(SessionDto.serializer(), newStore().getSession("snapshot-only"))

        assertMatchesRecording("session-optional-fields-missing.json", pretty(session))
    }

    private fun withTools(block: (FixThisTools) -> Unit) {
        val service = openService(openStore())
        val tools = FixThisTools(
            bridge = FakeFixThisBridge(),
            defaultPackageName = PACKAGE_NAME,
            projectRoot = projectRoot,
            feedbackService = service,
        )
        try {
            block(tools)
        } finally {
            tools.close()
        }
    }

    private fun openService(store: FeedbackSessionStore) = FeedbackSessionService(
        bridge = FakeFixThisBridge(),
        store = store,
        projectRoot = projectRoot.path,
        defaultPackageName = PACKAGE_NAME,
    )

    /** Leaves the snapshot as it was when the session opened, so only its events hold the feedback. */
    private fun rewindToStart(session: File) {
        val file = File(session, "session.json")
        val saved = Json.parseToJsonElement(file.readText()).jsonObject
        val start = saved.filterKeys { it in REQUIRED_SESSION_FIELDS } +
            ("updatedAtEpochMillis" to saved.getValue("createdAtEpochMillis"))
        file.writeText(JsonObject(start).toString())
    }

    private fun assertSessionMatchesRecording(sessionId: String) {
        val session = McpProtocol.json.encodeToJsonElement(SessionDto.serializer(), newStore().getSession(sessionId))
        assertMatchesRecording("session-$sessionId.json", pretty(session))
    }

    private fun openStore(): FeedbackSessionStore {
        copySavedSessions()
        return newStore()
    }

    private fun newStore(): FeedbackSessionStore {
        val paths = FeedbackSessionPaths(projectRoot)
        return FeedbackSessionStore(
            persistence = FeedbackSessionPersistence(paths),
            eventLogWriterProvider = { EventLogWriter(paths.eventLogDirectory(it)) },
            eventLogReaderProvider = { EventLogReader(paths.eventLogDirectory(it)) },
        )
    }

    private fun copySavedSessions(): File {
        val target = File(projectRoot, ".fixthis/feedback-sessions")
        File(FIXTURES, "feedback-sessions").copyRecursively(target, overwrite = true)
        return target
    }

    private fun assertMatchesRecording(name: String, actual: String) {
        val normalized = actual.replace(projectRoot.path, "<project>").trimEnd() + "\n"
        val recording = File(FIXTURES, "expected/$name")
        if (System.getenv("FIXTHIS_RECORD_COMPAT") == "1") {
            recording.parentFile.mkdirs()
            recording.writeText(normalized)
        }
        assertTrue(recording.isFile, "Missing recording: $recording")
        assertEquals(recording.readText(), normalized, "Output changed for data saved by FixThis 1.6.0: $name")
    }

    private fun pretty(element: JsonElement): String = PRETTY.encodeToString(JsonElement.serializer(), element)

    private companion object {
        const val PACKAGE_NAME = "io.github.beyondwin.fixthis.sample"
        val FIXTURES = File("src/test/resources/compat/v1.6.0")
        val PRETTY = Json { prettyPrint = true }
        val SESSION_IDS = listOf("snapshot-only", "event-replay", "checkpointed", "closed")
        val REQUIRED_SESSION_FIELDS =
            setOf("sessionId", "packageName", "projectRoot", "createdAtEpochMillis", "updatedAtEpochMillis")
        val REQUIRED_ITEM_FIELDS =
            setOf("itemId", "screenId", "createdAtEpochMillis", "updatedAtEpochMillis", "target", "comment")

        fun feedback(sessionId: String = "event-replay", block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}) = buildJsonObject {
            put("sessionId", sessionId)
            block()
        }

        val READ_FEEDBACK_REQUESTS = listOf(
            "default" to feedback(),
            "compact" to feedback { put("detailMode", "compact") },
            "full" to feedback { put("detailMode", "full") },
            "include-all" to feedback { put("includeAll", true) },
            "item" to feedback { put("itemId", "log-item-1") },
        )
        val LIST_REQUESTS = listOf(
            Triple("list-feedback", "fixthis_list_feedback", feedback()),
            Triple("list-feedback-include-all", "fixthis_list_feedback", feedback { put("includeAll", true) }),
            Triple("list-sessions", "fixthis_list_feedback_sessions", buildJsonObject { put("includeClosed", true) }),
        )
    }
}
