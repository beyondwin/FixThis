package io.github.beyondwin.fixthis.mcp.console

import io.github.beyondwin.fixthis.mcp.fixtures.ConsoleHttpTestClient
import io.github.beyondwin.fixthis.mcp.session.FakeFixThisBridge
import io.github.beyondwin.fixthis.mcp.session.FeedbackSessionService
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionStore
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/** Keeps the "HTTP routes" table of the console contract equal to the routes the server accepts. */
class ConsoleRouteDocumentationTest {
    private val documented: Map<String, Set<String>> = documentedRoutes()

    @Test
    fun serverAcceptsExactlyTheDocumentedMethods() {
        val projectRoot = Files.createTempDirectory("fixthis-routes").toFile()
        val service = FeedbackSessionService(
            bridge = FakeFixThisBridge(),
            store = FeedbackSessionStore(),
            projectRoot = projectRoot.path,
            defaultPackageName = "io.github.beyondwin.fixthis.sample",
        )
        val server = FeedbackConsoleServer(service = service, port = 0)
        server.start()
        try {
            val client = ConsoleHttpTestClient(server.url)
            val accepted = documented.keys.associateWith { path ->
                METHODS.filterTo(mutableSetOf()) { method -> client.status(path, method) != METHOD_NOT_ALLOWED }
            }
            assertEquals(documented, accepted)
        } finally {
            server.stop()
            projectRoot.deleteRecursively()
        }
    }

    @Test
    fun everyPathInTheRouteCodeIsDocumented() {
        val literals = File("src/main/kotlin/io/github/beyondwin/fixthis/mcp/console")
            .listFiles { file -> file.name.endsWith("Routes.kt") }
            .orEmpty()
            .flatMap { file -> PATH_LITERAL.findAll(file.readText()).map { it.groupValues[1] } }
            .map { it.removePrefix("^").removeSuffix("$").replace("([^/]+)", PLACEHOLDER) }
            .filterNot { literal -> NON_ROUTE_PREFIXES.any(literal::startsWith) }
            .toSet()
        val paths = documented.keys.map { it.replace(Regex("\\{[^}]+}"), PLACEHOLDER) }

        val missing = literals.filterNot { literal ->
            when {
                literal == "/" || !literal.startsWith("/api/") -> paths.any { it.endsWith(literal) }
                literal.endsWith("/") -> paths.any { it.startsWith(literal) }
                else -> literal in paths
            }
        }

        assertEquals(emptyList(), missing)
    }

    private fun ConsoleHttpTestClient.status(path: String, method: String): Int {
        val body = "{}".takeIf { method != "GET" && method != "HEAD" }
        val connection = connection(path.replace(Regex("\\{[^}]+}"), "unknown"), method, body)
        return try {
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

    private fun documentedRoutes(): Map<String, Set<String>> {
        val contract = File("../docs/reference/feedback-console-contract.md").readText()
        val section = contract.substringAfter("\n## HTTP routes\n").substringBefore("\n## ")
        return Regex("""^\| ([A-Z, ]+) \| `([^`]+)` \|""", RegexOption.MULTILINE).findAll(section)
            .associate { row -> row.groupValues[2] to row.groupValues[1].split(", ").toSet() }
    }

    private companion object {
        const val METHOD_NOT_ALLOWED = 405
        const val PLACEHOLDER = "{}"
        val METHODS = listOf("GET", "HEAD", "POST", "PUT", "DELETE")
        val PATH_LITERAL = Regex("\"(\\^?/[^\"]*)\"")

        // OpenSourceRoutes also names Android Studio launchers and file suffixes.
        val NON_ROUTE_PREFIXES = listOf("/Applications/", "/opt/", "/\${")
    }
}
