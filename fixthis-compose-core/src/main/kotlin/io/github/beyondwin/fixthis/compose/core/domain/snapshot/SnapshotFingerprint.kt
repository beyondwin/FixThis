package io.github.beyondwin.fixthis.compose.core.domain.snapshot

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS
import java.security.MessageDigest

object SnapshotFingerprint {
    private const val FINGERPRINT_BYTE_LENGTH = 8

    /**
     * Fingerprints the values a bridge capture reports. Returns null when a display value is missing or unknown,
     * because a partial fingerprint cannot be compared with a complete one.
     */
    @Suppress("LongParameterList")
    fun fromCapture(
        activityName: String?,
        orientation: String?,
        widthPx: Int?,
        heightPx: Int?,
        densityDpi: Int?,
        windowMode: String?,
        systemUiKind: String?,
    ): String? {
        val knownOrientation = ScreenOrientation.entries.find { it.name == orientation }
        val knownWindowMode = WindowMode.entries.find { it.name == windowMode }
        val complete = listOf(knownOrientation, widthPx, heightPx, densityDpi, knownWindowMode).all { it != null }
        if (!complete) return null
        return hash(
            listOf(
                activityName.orEmpty(),
                knownOrientation?.name.orEmpty(),
                "$widthPx×$heightPx@$densityDpi",
                knownWindowMode?.name.orEmpty(),
                systemUiKind.orEmpty(),
            ),
        )
    }

    @Suppress("DEPRECATION")
    @Deprecated(UNUSED_BY_FIXTHIS)
    fun compute(snapshot: Snapshot): String? {
        val components =
            listOf(
                snapshot.activityName.orEmpty(),
                snapshot.orientation?.name.orEmpty(),
                "${snapshot.widthPx}×${snapshot.heightPx}@${snapshot.densityDpi}",
                snapshot.windowMode?.name.orEmpty(),
                snapshot.systemUiKind.orEmpty(),
            )
        if (components.all { it.isEmpty() || it.contains("null") }) return null
        return hash(components)
    }

    private fun hash(components: List<String>): String {
        val digest =
            MessageDigest.getInstance("SHA-256")
                .digest(components.joinToString("|").toByteArray(Charsets.UTF_8))
        return digest.take(FINGERPRINT_BYTE_LENGTH).joinToString("") { "%02x".format(it) }
    }
}
