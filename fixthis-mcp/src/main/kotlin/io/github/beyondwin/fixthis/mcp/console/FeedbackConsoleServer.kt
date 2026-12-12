package io.github.beyondwin.fixthis.mcp.console

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.beyondwin.fixthis.cli.BridgeConnectionException
import io.github.beyondwin.fixthis.mcp.console.events.ConsoleEventBus
import io.github.beyondwin.fixthis.mcp.session.FeedbackSessionService
import io.github.beyondwin.fixthis.mcp.session.draft.DraftSaveService
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.FeedbackSessionException
import io.github.beyondwin.fixthis.mcp.session.lifecycle.store.SESSION_CLOSED_PREFIX
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

private const val HTTP_SERVICE_UNAVAILABLE = 503

private data class FeedbackConsoleServerConfig(
    val service: FeedbackSessionService,
    val host: String,
    val port: Int,
    val consoleAssetsDir: File?,
    val eventBus: ConsoleEventBus,
    val consoleToken: String = UUID.randomUUID().toString(),
) {
    val packagedIndexHtml: String? =
        if (consoleAssetsDir == null) FeedbackConsoleAssets.html(null) else null
    val assetsWatcher: ConsoleAssetsWatcher? =
        consoleAssetsDir?.let { ConsoleAssetsWatcher(it, eventBus) }
}

internal data class FeedbackConsoleServerLifecycle(
    val startAssetsWatcher: () -> Unit = {},
    val stopAssetsWatcher: () -> Unit = {},
    val sessionUpdateSubscriptionFactory: (() -> AutoCloseable)? = null,
)

class FeedbackConsoleServer private constructor(
    private val host: String,
    private val port: Int,
    private val consoleToken: String,
    private val routeTable: ConsoleRouteTable,
    private val lifecycle: FeedbackConsoleServerLifecycle,
    private val diagnosticsSink: (String) -> Unit,
) {
    constructor(
        service: FeedbackSessionService,
        host: String = "127.0.0.1",
        port: Int = 0,
        consoleAssetsDir: File? = null,
        eventBus: ConsoleEventBus = ConsoleEventBus(),
        diagnosticsSink: (String) -> Unit = { System.err.print(it) },
    ) : this(
        config = FeedbackConsoleServerConfig(
            service = service,
            host = host,
            port = port,
            consoleAssetsDir = consoleAssetsDir,
            eventBus = eventBus,
        ),
        diagnosticsSink = diagnosticsSink,
    )

    private constructor(
        config: FeedbackConsoleServerConfig,
        diagnosticsSink: (String) -> Unit,
    ) : this(
        host = config.host,
        port = config.port,
        consoleToken = config.consoleToken,
        routeTable = consoleRouteTable(config),
        lifecycle = FeedbackConsoleServerLifecycle(
            startAssetsWatcher = { config.assetsWatcher?.start() },
            stopAssetsWatcher = { config.assetsWatcher?.stop() },
            sessionUpdateSubscriptionFactory = {
                config.service.subscribeVerificationReceiptUpdates { session ->
                    config.eventBus.emitSessionUpdated(session)
                }
            },
        ),
        diagnosticsSink = diagnosticsSink,
    )

    internal constructor(
        routes: List<ConsoleRoute>,
        host: String = "127.0.0.1",
        port: Int = 0,
        lifecycle: FeedbackConsoleServerLifecycle = FeedbackConsoleServerLifecycle(),
        diagnosticsSink: (String) -> Unit = { System.err.print(it) },
    ) : this(
        host = host,
        port = port,
        consoleToken = UUID.randomUUID().toString(),
        routeTable = ConsoleRouteTable(routes),
        lifecycle = lifecycle,
        diagnosticsSink = diagnosticsSink,
    )

    private val lock = Any()
    private var server: HttpServer? = null
    private var executor: ExecutorService? = null
    private var sessionUpdateSubscription: AutoCloseable? = null

    internal val originUrl: String
        get() = "http://${host.toUrlHost()}:${runningServer().address.port}"

    val url: String
        get() = "$originUrl/#$CONSOLE_TOKEN_QUERY=${URLEncoder.encode(consoleToken, Charsets.UTF_8)}"

    internal fun consoleTokenForTests(): String = consoleToken

    fun start(): String = synchronized(lock) {
        server?.let { return@synchronized url }
        var acquiredSubscription: AutoCloseable? = null
        var acquiredExecutor: ExecutorService? = null
        var acquiredServer: HttpServer? = null
        var assetsStartAttempted = false
        var completed = false
        try {
            acquiredSubscription = lifecycle.sessionUpdateSubscriptionFactory?.invoke()
            acquiredExecutor = consoleHttpExecutor()
            val createdServer = HttpServer.create(InetSocketAddress(InetAddress.getByName(host), port), 0)
            acquiredServer = createdServer
            createdServer.createContext("/") { exchange -> dispatchAcceptedRequest(exchange, createdServer) }
            createdServer.executor = acquiredExecutor
            createdServer.start()
            assetsStartAttempted = true
            lifecycle.startAssetsWatcher()
            sessionUpdateSubscription = acquiredSubscription
            executor = acquiredExecutor
            server = acquiredServer
            val startedUrl = url
            completed = true
            startedUrl
        } finally {
            if (!completed) {
                rollbackStart(assetsStartAttempted, acquiredServer, acquiredExecutor, acquiredSubscription)
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            lifecycle.stopAssetsWatcher()
            server?.stop(0)
            server = null
            executor?.shutdownNow()
            executor = null
            sessionUpdateSubscription?.close()
            sessionUpdateSubscription = null
        }
    }

    private fun runningServer(): HttpServer = synchronized(lock) {
        server ?: throw IllegalStateException("Feedback console server is not running")
    }

    private fun rollbackStart(
        assetsStartAttempted: Boolean,
        acquiredServer: HttpServer?,
        acquiredExecutor: ExecutorService?,
        acquiredSubscription: AutoCloseable?,
    ) {
        server = null
        executor = null
        sessionUpdateSubscription = null
        if (assetsStartAttempted) runCatching { lifecycle.stopAssetsWatcher() }
        runCatching { acquiredServer?.stop(0) }
        runCatching { acquiredExecutor?.shutdownNow() }
        runCatching { acquiredSubscription?.close() }
    }

    private fun runningPortOrNull(): Int? = synchronized(lock) { server?.address?.port }

    private fun publishedPortOrNull(acceptingServer: HttpServer): Int? = synchronized(lock) {
        server?.takeIf { it === acceptingServer }?.address?.port
    }

    private companion object {
        fun consoleRouteTable(
            config: FeedbackConsoleServerConfig,
            drafts: DraftSaveService = DraftSaveService(),
        ) = ConsoleRouteTable(
            listOf(
                ServerVersionRoutes(),
                ConsoleEventRoutes(config.service, config.eventBus),
                ConsoleEventDiagnosticsRoutes(config.eventBus),
                SessionRoutes(
                    drafts = drafts,
                    service = config.service,
                    consoleAssetsDir = config.consoleAssetsDir,
                    eventBus = config.eventBus,
                    packagedIndexHtml = config.packagedIndexHtml,
                ),
                DeviceRoutes(config.service, config.eventBus),
                ConnectionRoutes(config.service, config.eventBus),
                PreviewRoutes(config.service, config.eventBus),
                FeedbackItemRoutes(config.service, config.eventBus, drafts),
                ArtifactRoutes(config.service),
                OpenSourceRoutes(config.service),
                HandoffPreviewRoutes(config.service),
                MarkHandedOffRoutes(config.service, config.eventBus),
            ),
        )
    }

    private fun dispatchAcceptedRequest(exchange: HttpExchange, acceptingServer: HttpServer) {
        val runningPort = publishedPortOrNull(acceptingServer)
        if (runningPort == null) {
            exchange.closeQuietly()
            return
        }
        dispatch(exchange, runningPort)
    }

    internal fun dispatch(exchange: HttpExchange) {
        dispatch(exchange, runningPortOrNull())
    }

    private fun dispatch(exchange: HttpExchange, runningPort: Int?) {
        try {
            if (exchange.requiresConsoleApiGuard() && runningPort != null) {
                exchange.requireConsoleApiAllowed(
                    ConsoleRequestAuthConfig(
                        token = consoleToken,
                        host = host,
                        port = runningPort,
                    ),
                )
            }
            if (!routeTable.handle(exchange)) {
                exchange.trySendErrorJson(404, "Not found")
            }
        } catch (error: FeedbackConsoleHttpException) {
            exchange.trySendErrorJson(
                status = error.statusCode,
                error = error.errorCode ?: error.message,
                message = error.message,
                action = error.action,
            )
        } catch (error: FeedbackSessionException) {
            val httpError = error.toConsoleHttpException()
            exchange.trySendErrorJson(
                status = httpError.statusCode,
                error = httpError.errorCode ?: httpError.message,
                message = httpError.message,
                action = httpError.action,
            )
        } catch (error: BridgeConnectionException) {
            exchange.trySendErrorJson(HTTP_SERVICE_UNAVAILABLE, error.message ?: "FixThis bridge is not connected")
        } catch (error: Throwable) {
            if (error.isClientDisconnect()) {
                exchange.closeQuietly()
                return
            }
            diagnosticsSink(
                "FeedbackConsoleServer: ${error::class.java.name}: ${error.message}\n${error.stackTraceToString()}",
            )
            exchange.trySendErrorJson(500, error.message ?: error::class.java.simpleName)
        }
    }
}

private fun consoleHttpExecutor(): ExecutorService {
    val requestIds = AtomicInteger(0)
    return Executors.newCachedThreadPool { task ->
        Thread(task, "fixthis-console-http-${requestIds.incrementAndGet()}")
    }
}

private data class FeedbackSessionHttpMapping(
    val prefix: String,
    val statusCode: Int,
    val errorCode: String,
)

private val feedbackSessionHttpMappings =
    listOf(
        FeedbackSessionHttpMapping("SESSION_NOT_FOUND:", 404, "unknown_feedback_session"),
        FeedbackSessionHttpMapping("Unknown feedback session:", 404, "unknown_feedback_session"),
        FeedbackSessionHttpMapping("Unknown feedback item:", 404, "unknown_feedback_item"),
        FeedbackSessionHttpMapping("PREVIEW_NOT_FOUND:", 404, "preview_not_found"),
        FeedbackSessionHttpMapping("PREVIEW_SCREENSHOT_NOT_FOUND:", 404, "preview_not_found"),
        FeedbackSessionHttpMapping("SCREEN_NOT_FOUND:", 400, "preview_not_found"),
        FeedbackSessionHttpMapping("NO_DRAFT_FEEDBACK:", 409, "no_draft_feedback"),
        FeedbackSessionHttpMapping(SESSION_CLOSED_PREFIX, 409, "session_closed"),
        FeedbackSessionHttpMapping("NO_ACTIVE_SESSION:", 409, "unknown_feedback_session"),
        FeedbackSessionHttpMapping("ITEM_NOT_EDITABLE:", 409, "item_not_editable"),
        FeedbackSessionHttpMapping("DEVICE_NOT_AVAILABLE:", 409, "device_not_available"),
        FeedbackSessionHttpMapping("PREVIEW_SAVE_IN_PROGRESS:", 409, "preview_save_in_progress"),
    )

private fun FeedbackSessionException.toConsoleHttpException(): FeedbackConsoleHttpException {
    val text = message ?: "Feedback session request failed"
    val mapping = feedbackSessionHttpMappings.firstOrNull { text.startsWith(it.prefix) }
    return FeedbackConsoleHttpException(
        statusCode = mapping?.statusCode ?: 500,
        message = text,
        errorCode = mapping?.errorCode,
    )
}
