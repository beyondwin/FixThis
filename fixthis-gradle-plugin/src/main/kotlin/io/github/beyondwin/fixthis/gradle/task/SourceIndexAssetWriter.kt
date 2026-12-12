package io.github.beyondwin.fixthis.gradle.task

import java.io.File

// Mirrors BridgeSourceIndexReader. The included plugin build cannot depend on Android.
private const val MAX_SOURCE_INDEX_ASSET_BYTES = 4 * 1024 * 1024

internal fun writeSourceIndex(output: File, json: String) {
    val bytes = json.toByteArray(Charsets.UTF_8)
    require(bytes.size <= MAX_SOURCE_INDEX_ASSET_BYTES) {
        "FixThis source index is ${bytes.size} UTF-8 bytes. The debug sidekick limit is $MAX_SOURCE_INDEX_ASSET_BYTES bytes. " +
            "Reduce indexed sources or set fixthis.generateSourceIndex.set(false) and rebuild without source hints."
    }
    output.writeBytes(bytes)
}
