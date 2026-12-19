package io.github.beyondwin.fixthis.cli.runtime

import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Runs independent device reads at the same time and returns their results in order.
 * Each ADB call starts a process, so reading one after another uses up the capture deadline.
 * An interrupt or a failed read stops the others.
 */
internal fun <T> readConcurrently(reads: List<() -> T>): List<T> {
    val executor = Executors.newFixedThreadPool(reads.size) { task ->
        thread(start = false, isDaemon = true, name = "fixthis-runtime-evidence-read", block = task::run)
    }
    return try {
        reads.map { read -> executor.submit<T> { read() } }.map { it.get() }
    } catch (failure: ExecutionException) {
        throw failure.cause ?: failure
    } finally {
        executor.shutdownNow()
    }
}
