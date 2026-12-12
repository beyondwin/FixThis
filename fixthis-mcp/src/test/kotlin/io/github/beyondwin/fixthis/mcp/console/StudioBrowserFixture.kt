package io.github.beyondwin.fixthis.mcp.console

import io.github.beyondwin.fixthis.mcp.session.FakeFixThisBridge
import io.github.beyondwin.fixthis.mcp.session.FeedbackSessionService
import io.github.beyondwin.fixthis.mcp.session.lifecycle.event.eventlog.EventLogReader
import io.github.beyondwin.fixthis.mcp.session.lifecycle.event.eventlog.EventLogWriter
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionPaths
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionPersistence
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionStore
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO

fun main() {
    val root = Files.createTempDirectory("studio-browser-").toFile()
    val paths = FeedbackSessionPaths(root)
    val persistence = FeedbackSessionPersistence(paths)
    val store = FeedbackSessionStore(
        persistence = persistence,
        eventLogWriterProvider = { EventLogWriter(paths.eventLogDirectory(it)) },
        eventLogReaderProvider = { EventLogReader(paths.eventLogDirectory(it)) },
    )
    val image = BufferedImage(720, 1600, BufferedImage.TYPE_INT_RGB)
    val device = FakeFixThisBridge(snapshotMutator = { _, payload ->
        val path = payload.getValue("screenshot").jsonObject.getValue("desktopFullPath").jsonPrimitive.content
        check(File(path).canonicalFile.startsWith(root.canonicalFile))
        ImageIO.write(image, "png", File(path))
        payload
    })
    device.selectDevice(device.devices().single().serial)
    val bridge = CountingRuntimeBridge(device)
    val service = FeedbackSessionService(bridge, store, root.absolutePath, "io.github.beyondwin.fixthis.sample")
    val sessionId = service.openSession(null, newSession = true).sessionId
    val server = FeedbackConsoleServer(service, port = 0)
    try {
        server.start()
        val browser = ProcessBuilder("node", "scripts/console-browser-reliability.mjs", "--studio")
        browser.environment()["STUDIO_FIXTURE_URL"] = server.url
        check(browser.inheritIO().start().waitFor() == 0)
        val session = service.getSession(sessionId)
        check(session.items.size == 2 && session.screens.size == 2)
        check(session.handoffBatches.single().itemIds == session.items.map { it.itemId })
        check(bridge.runtimeCalls.get() == 0)
        val events = EventLogReader(paths.eventLogDirectory(sessionId)).readAll()
        check(events.count { it.type == "addScreenWithItems" } == 2)
        check(events.count { it.type == "markSent" } == 1)
        println("PASS Studio HTTP: 2 saves, 1 batch, 0 diagnostic calls")
    } finally {
        server.stop()
        root.deleteRecursively()
    }
}
