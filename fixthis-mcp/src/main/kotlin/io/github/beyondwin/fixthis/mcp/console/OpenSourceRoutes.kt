package io.github.beyondwin.fixthis.mcp.console

import com.sun.net.httpserver.HttpExchange
import io.github.beyondwin.fixthis.compose.core.model.SourceCandidate
import io.github.beyondwin.fixthis.mcp.session.FeedbackSessionService
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.nio.file.Files
import java.util.concurrent.TimeUnit

private const val SOURCE_UNAVAILABLE = 422

@Serializable
private data class OpenSourceRequest(
    val sessionId: String,
    val itemId: String,
    val candidateIndex: Int,
    val callSiteIndex: Int? = null,
    val expectedFile: String,
    val expectedLine: Int? = null,
)

internal class OpenSourceRoutes(
    private val service: FeedbackSessionService,
    private val launch: (File, Int?) -> Boolean = ::launchStudio,
) : ConsoleRoute {
    override fun matches(path: String): Boolean = path == "/api/open-source"

    override fun handle(exchange: HttpExchange) {
        exchange.requireMethod("POST") {
            val request = exchange.decodeJsonBody(OpenSourceRequest.serializer())
            val (file, line) = savedLocation(request)
            if (!launch(file, line)) {
                throw FeedbackConsoleHttpException(
                    HttpURLConnection.HTTP_UNAVAILABLE,
                    "Cannot start Android Studio. Set FIXTHIS_STUDIO_EXECUTABLE to its launcher and restart FixThis.",
                )
            }
            exchange.sendJson(HttpURLConnection.HTTP_OK, buildJsonObject { put("requested", true) })
        }
    }

    private fun savedLocation(request: OpenSourceRequest): Pair<File, Int?> {
        val item = service.findSession(request.sessionId)?.items?.singleOrNull { it.itemId == request.itemId }
            ?: throw FeedbackConsoleHttpException(HttpURLConnection.HTTP_NOT_FOUND, "Saved note unavailable.")
        val candidate = item.sourceCandidates.getOrNull(request.candidateIndex) ?: changedSource()
        val site = request.callSiteIndex?.let { candidate.callSites.getOrNull(it) ?: changedSource() }
        val path = site?.file ?: candidate.repoFile ?: candidate.file
        val line = if (site == null) candidate.line else site.line
        if (path != request.expectedFile || line != request.expectedLine) changedSource()
        val root = service.configuredProjectRoot
        val file = resolveStudioSource(root, candidate, site?.file)
        if (file == null || (line != null && line < 1)) {
            throw FeedbackConsoleHttpException(SOURCE_UNAVAILABLE, "Cannot locate a unique source file in this project. Check the saved path.")
        }
        return file to line
    }

    private fun changedSource(): Nothing = throw FeedbackConsoleHttpException(HttpURLConnection.HTTP_CONFLICT, "Source hints changed. Reopen the saved note.")
}

// The plugin records calls relative to the module, or to the repository for external modules.
internal fun resolveStudioSource(root: File, candidate: SourceCandidate, callSite: String?): File? {
    val repoPath = candidate.repoFile
    val paths = buildSet {
        if (callSite == null) {
            add(repoPath ?: candidate.file)
        } else {
            add(callSite)
            if (repoPath != null && repoPath.endsWith("/${candidate.file}")) {
                add(repoPath.removeSuffix(candidate.file) + callSite)
            }
        }
    }
    return paths.mapNotNull { projectSource(root, it) }.distinct().singleOrNull()
}

private fun projectSource(root: File, path: String): File? {
    val invalidCharacter = path.any { it.isISOControl() || it == ':' || it == '\\' }
    val invalidSegment = path.split('/').any { it.isBlank() || it.startsWith('.') }
    val file = File(root, path)
    if (invalidCharacter || invalidSegment || file.extension !in setOf("kt", "java", "xml")) return null
    return try {
        file.takeIf {
            it.canonicalFile == it &&
                it.toPath().startsWith(root.toPath()) &&
                Files.isRegularFile(it.toPath()) &&
                it.canRead()
        }
    } catch (_: IOException) {
        null
    }
}

private const val LAUNCH_CHECK_MILLIS = 350L

internal fun studioCommand(executable: File, source: File, line: Int?): List<String> = buildList {
    add(executable.absolutePath)
    if (line != null) {
        add("--line")
        add(line.toString())
    }
    add(source.absolutePath)
}

private fun launchStudio(source: File, line: Int?): Boolean {
    val override = System.getenv("FIXTHIS_STUDIO_EXECUTABLE")?.takeIf { it.isNotBlank() }
    val defaults = listOf(
        "/Applications/Android Studio.app/Contents/MacOS/studio",
        "/opt/android-studio/bin/studio",
        "/opt/android-studio/bin/studio.sh",
        "C:/Program Files/Android/Android Studio/bin/studio64.exe",
    )
    val executable = (override?.let { listOf(it) } ?: defaults).map(::File)
        .firstOrNull { it.isAbsolute && it.isFile && it.canExecute() } ?: return false
    return try {
        val process = ProcessBuilder(studioCommand(executable, source, line))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        process.outputStream.close()
        !process.waitFor(LAUNCH_CHECK_MILLIS, TimeUnit.MILLISECONDS) || process.exitValue() == 0
    } catch (_: IOException) {
        false
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        false
    }
}
