package io.github.beyondwin.fixthis.cli.bridge

import io.github.beyondwin.fixthis.cli.AdbDevice
import io.github.beyondwin.fixthis.cli.AdbException
import io.github.beyondwin.fixthis.cli.AdbFacade
import io.github.beyondwin.fixthis.cli.AdbResult
import io.github.beyondwin.fixthis.cli.BridgeSocket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class AdbForwardingBridgeTransportTest {
    @Test
    fun aPortTakenByAnotherProcessIsReplacedWithANewOne() {
        val adb = ForwardingAdb(mapOf(40_001 to PORT_TAKEN))

        assertEquals(40_002, connect(adb))

        assertEquals(listOf(40_001, 40_002), adb.forwarded)
        assertEquals(listOf(40_002), adb.removed)
    }

    @Test
    fun portRetriesStopAfterThreeAttempts() {
        val adb = ForwardingAdb((40_001..40_010).associateWith { PORT_TAKEN })

        val error = assertThrows(AdbException::class.java) { connect(adb) }

        assertEquals(PORT_TAKEN, error.result.stderr)
        assertEquals(3, adb.forwarded.size)
        assertEquals(emptyList<Int>(), adb.removed)
    }

    @Test
    fun otherForwardFailuresAreNotRetried() {
        val adb = ForwardingAdb(mapOf(40_001 to "adb: device offline"))

        assertThrows(AdbException::class.java) { connect(adb) }

        assertEquals(listOf(40_001), adb.forwarded)
    }

    private fun connect(adb: AdbFacade): Int {
        var nextPort = 40_000
        var connected = 0
        AdbForwardingBridgeTransport(
            portAllocator = { ++nextPort },
            socketConnector = { port ->
                connected = port
                EmptySocket()
            },
        ).withSocket(adb, session, ActiveBridgeRequest(adb)) { }
        return connected
    }

    private class EmptySocket : BridgeSocket {
        override val input = ByteArrayInputStream(ByteArray(0))
        override val output = ByteArrayOutputStream()
        override var readTimeoutMillis = 0
        override fun close() = Unit
    }

    private class ForwardingAdb(private val failures: Map<Int, String>) : AdbFacade {
        val forwarded = mutableListOf<Int>()
        val removed = mutableListOf<Int>()

        override fun forward(localPort: Int, socketAddress: String) {
            forwarded += localPort
            failures[localPort]?.let { throw AdbException(listOf("adb", "forward"), AdbResult(1, "", it)) }
        }
        override fun removeForward(localPort: Int) {
            removed += localPort
        }
        override fun devices(): List<AdbDevice> = emptyList()
        override fun runAsCat(packageName: String, path: String): String = error("not used")
        override fun pull(androidPath: String, destination: File) = error("not used")
        override fun launchApp(packageName: String) = error("not used")
    }

    private companion object {
        const val PORT_TAKEN = "adb: error: cannot bind listener: Address already in use"
        val session = SidekickSession(
            packageName = "io.example.app",
            socketName = "fixthis_io.example.app",
            socketAddress = "localabstract:fixthis_io.example.app",
            token = "token-1",
            sidekickVersion = "1.0",
            bridgeProtocolVersion = "1.3",
            createdAtEpochMillis = 1,
            processStartEpochMillis = 1,
        )
    }
}
