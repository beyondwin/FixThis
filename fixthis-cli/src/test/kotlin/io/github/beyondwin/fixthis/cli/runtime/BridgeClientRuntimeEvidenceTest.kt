package io.github.beyondwin.fixthis.cli.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class BridgeClientRuntimeEvidenceTest {
    @Test
    fun expiredBudgetRetainsCompletedContextAndCancelsPendingRequests() {
        val past = System.nanoTime() - 1L
        val ready = CompletableFuture.completedFuture("fingerprint")
        val pending = CompletableFuture<String>()
        assertEquals("fingerprint", ready.getBefore(past))
        assertEquals(null, pending.getBefore(past))
        assertTrue(pending.isCancelled)
    }

    @Test
    fun interruptedContextStopsBeforeTheNextWait() {
        val pending = CompletableFuture<String>()
        try {
            assertThrows(InterruptedException::class.java) {
                Thread.currentThread().interrupt()
                pending.getBefore(System.nanoTime() + TimeUnit.SECONDS.toNanos(1))
            }
            assertTrue(pending.isCancelled)
        } finally {
            Thread.interrupted()
        }
    }
}
