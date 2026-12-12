package io.github.beyondwin.fixthis.mcp.session.draft

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal const val DRAFT_INSTANCE_HEADER = "X-FixThis-Draft-Instance"
internal const val DRAFT_REVISION_HEADER = "X-FixThis-Draft-Revision"

/** Per-console optimistic revisions. A restart invalidates browser recovery bases. */
internal class DraftSaveService {
    val instance = UUID.randomUUID().toString()
    private class Revision(var value: Long = 0L)
    private val revisions = ConcurrentHashMap<String, Revision>()

    private fun revision(sessionId: String) = revisions.computeIfAbsent(sessionId) { Revision() }

    fun <T> snapshot(sessionId: String, read: () -> T): Pair<T, String> {
        val rev = revision(sessionId)
        return synchronized(rev) { read() to rev.value.toString() }
    }

    fun currentRev(sessionId: String): String = snapshot(sessionId) { Unit }.second

    // The HTTP handler is blocking. Hold only this session's monitor through persistence,
    // never through writing the HTTP response. Exceptions leave the revision unchanged.
    fun <T> save(sessionId: String, ifMatch: String?, clientInstance: String?, persist: () -> T): Pair<T, String> {
        val rev = revision(sessionId)
        return synchronized(rev) {
            val tag = ifMatch?.trim()
            val matches = if (tag == null) rev.value == 0L else tag.removeSurrounding("\"") == rev.value.toString()
            val restarted = clientInstance != null && clientInstance != instance
            if (tag != "*" && (!matches || restarted)) {
                throw StaleDraftRevisionException(rev.value.toString())
            }
            val result = persist()
            rev.value++
            result to rev.value.toString()
        }
    }

    fun commitSave(sessionId: String, ifMatch: String?): String = save(sessionId, ifMatch, null) { Unit }.second
}

internal class StaleDraftRevisionException(
    val currentRev: String,
) : RuntimeException("Stale draft save: current rev is $currentRev")
