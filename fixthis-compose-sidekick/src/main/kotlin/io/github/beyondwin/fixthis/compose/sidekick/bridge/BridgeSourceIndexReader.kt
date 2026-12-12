package io.github.beyondwin.fixthis.compose.sidekick.bridge

import android.content.Context
import io.github.beyondwin.fixthis.compose.core.source.SourceIndex
import java.io.ByteArrayOutputStream
import java.io.InputStream

private fun Context.hasAsset(path: String): Boolean = runCatching {
    assets.open(path).use { true }
}.getOrDefault(false)

internal fun Context.readSourceIndexResult(path: String): BridgeSourceIndexResult = if (!hasAsset(path)) {
    BridgeSourceIndexResult(sourceIndexAvailable = false)
} else {
    readSourceIndexAsset { assets.open(path) }
}

internal fun readSourceIndexAsset(open: () -> InputStream): BridgeSourceIndexResult = readBoundedIndex(open).fold(
    onSuccess = ::decodeSourceIndex,
    onFailure = ::sourceIndexUnavailable,
)

private fun decodeSourceIndex(json: String): BridgeSourceIndexResult = runCatching {
    BridgeSourceIndexResult(
        sourceIndexAvailable = true,
        sourceIndex = BridgeProtocol.json.decodeFromString(SourceIndex.serializer(), json),
    )
}.getOrElse {
    BridgeSourceIndexResult(sourceIndexAvailable = false, sourceIndexError = "Invalid source index JSON")
}

private fun sourceIndexUnavailable(error: Throwable): BridgeSourceIndexResult = BridgeSourceIndexResult(
    sourceIndexAvailable = false,
    sourceIndexError = error.message ?: error::class.java.simpleName,
)

private fun readBoundedIndex(open: () -> InputStream): Result<String> = runCatching {
    open().use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_SOURCE_INDEX_ASSET_BYTES) throw SourceIndexAssetTooLargeException()
            output.write(buffer, 0, read)
        }
        output.toString(Charsets.UTF_8.name())
    }
}

private class SourceIndexAssetTooLargeException :
    IllegalStateException(
        "Source index asset exceeds $MAX_SOURCE_INDEX_ASSET_BYTES bytes",
    )

private const val MAX_SOURCE_INDEX_ASSET_BYTES = 4 * 1024 * 1024
