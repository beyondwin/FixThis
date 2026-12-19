package io.github.beyondwin.fixthis.cli.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ConcurrentReadsTest {
    @Test
    fun resultsKeepTheRequestedOrder() {
        val secondDone = CountDownLatch(1)

        val results = readConcurrently(
            listOf(
                {
                    secondDone.await()
                    "first"
                },
                { "second".also { secondDone.countDown() } },
            ),
        )

        assertEquals(listOf("first", "second"), results)
    }

    @Test
    fun aFailedReadThrowsItsOwnErrorAndStopsTheOthers() {
        val stopped = CountDownLatch(1)

        val error = assertThrows(IOException::class.java) {
            readConcurrently(listOf({ throw IOException("device gone") }, { blockUntilInterrupted(stopped) }))
        }

        assertEquals("device gone", error.message)
        assertTrue(stopped.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun anInterruptedCallerStopsEveryRead() {
        val started = CountDownLatch(2)
        val stopped = CountDownLatch(2)
        val read = {
            started.countDown()
            blockUntilInterrupted(stopped)
        }
        val caller = thread { runCatching { readConcurrently(listOf(read, read)) } }

        assertTrue(started.await(5, TimeUnit.SECONDS))
        caller.interrupt()

        assertTrue(stopped.await(5, TimeUnit.SECONDS))
    }

    private fun blockUntilInterrupted(stopped: CountDownLatch) {
        try {
            Thread.sleep(60_000)
        } catch (_: InterruptedException) {
            stopped.countDown()
        }
    }
}
