package io.github.beyondwin.fixthis.cli.bridge

import io.github.beyondwin.fixthis.cli.AdbException
import io.github.beyondwin.fixthis.cli.AdbFacade
import io.github.beyondwin.fixthis.cli.BridgeConnectionException
import io.github.beyondwin.fixthis.cli.BridgeSocket
import kotlinx.coroutines.CancellationException
import java.io.IOException

private const val BRIDGE_SOCKET_NAME_MAX_ATTEMPTS = 3
private const val FORWARD_PORT_MAX_ATTEMPTS = 3

internal class AdbForwardingBridgeTransport(
    private val portAllocator: () -> Int,
    private val socketConnector: (Int) -> BridgeSocket,
) : BridgeTransport {
    override fun <T> withSocket(
        adb: AdbFacade,
        session: SidekickSession,
        activeRequest: ActiveBridgeRequest,
        block: (BridgeSocket) -> T,
    ): T = try {
        val socket = openSocketWithSocketNameFallback(adb, session.socketName, activeRequest)
        activeRequest.throwIfCancelled()
        activeRequest.registerSocket(socket)
        activeRequest.throwIfCancelled()
        socket.use(block)
    } finally {
        activeRequest.cleanup()
    }

    private fun openSocketWithSocketNameFallback(
        adb: AdbFacade,
        sessionSocketName: String,
        activeRequest: ActiveBridgeRequest,
    ): BridgeSocket {
        var lastError: Throwable? = null
        var localPort: Int? = null
        for (attempt in 0 until BRIDGE_SOCKET_NAME_MAX_ATTEMPTS) {
            val candidate = if (attempt == 0) sessionSocketName else "$sessionSocketName-$attempt"
            val address = "localabstract:$candidate"
            val socket = try {
                val port = localPort?.also { adb.forward(it, address) } ?: forwardFreePort(adb, address, activeRequest)
                localPort = port
                activeRequest.markForwardEstablished()
                socketConnector(port)
            } catch (error: IOException) {
                lastError = error
                null
            }
            if (socket != null) {
                return socket
            }
        }
        throw BridgeConnectionException(
            "Could not connect to FixThis bridge socket $sessionSocketName " +
                "(also tried $sessionSocketName-1, $sessionSocketName-2): " +
                (lastError?.message ?: "unknown error"),
        )
    }

    /** Another process can take the chosen port before ADB binds it, so try again with a new one. */
    private fun forwardFreePort(adb: AdbFacade, address: String, activeRequest: ActiveBridgeRequest): Int {
        var attempt = 1
        while (true) {
            val port = portAllocator()
            activeRequest.registerForwardPort(port)
            try {
                adb.forward(port, address)
                return port
            } catch (error: AdbException) {
                if (attempt++ >= FORWARD_PORT_MAX_ATTEMPTS || !error.isPortTaken()) throw error
            }
        }
    }

    private fun AdbException.isPortTaken(): Boolean = "cannot bind" in result.stderr
}

internal class ActiveBridgeRequest(private val adb: AdbFacade) {
    private val lock = Object()
    private var localPort: Int? = null
    private var forwardEstablished = false
    private var forwardRemoved = false
    private var socket: BridgeSocket? = null
    private var cancelled = false

    fun registerForwardPort(port: Int) {
        synchronized(lock) {
            localPort = port
            forwardEstablished = false
            forwardRemoved = false
            socket = null
        }
    }

    fun markForwardEstablished() {
        val shouldRemove = synchronized(lock) {
            forwardEstablished = true
            cancelled
        }
        if (shouldRemove) removeForwardOnce()
    }

    fun registerSocket(socket: BridgeSocket) {
        val shouldClose = synchronized(lock) {
            this.socket = socket
            cancelled
        }
        if (shouldClose) runCatching { socket.close() }
    }

    fun cancel() {
        val socketToClose = synchronized(lock) {
            cancelled = true
            socket
        }
        runCatching { socketToClose?.close() }
        removeForwardOnce()
    }

    fun cleanup() {
        removeForwardOnce()
    }

    fun throwIfCancelled() {
        if (synchronized(lock) { cancelled }) {
            throw CancellationException("Bridge request cancelled")
        }
    }

    private fun removeForwardOnce() {
        val port = synchronized(lock) {
            if (!forwardEstablished || forwardRemoved) return
            val registeredPort = localPort ?: return
            forwardRemoved = true
            registeredPort
        }
        runCatching { adb.removeForward(port) }
    }
}
