package io.github.beyondwin.fixthis.compose.sidekick.bridge

import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.FileNotFoundException
import java.io.InputStream

/** The opt-out marker also works when the plugin generates no build metadata. */
internal fun screenshotsEnabled(open: (String) -> InputStream): Boolean = runCatching {
    if (openOptional(open, "fixthis/screenshots-disabled")?.use { true } == true) return@runCatching false
    val metadata = openOptional(open, "fixthis/fixthis-build-info.json") ?: return@runCatching true
    val info = BridgeProtocol.json.parseToJsonElement(metadata.bufferedReader().use { it.readText() }).jsonObject
    val include = info["includeScreenshots"] ?: return@runCatching true
    include.jsonPrimitive.booleanOrNull == true
}.getOrDefault(false)

private fun openOptional(open: (String) -> InputStream, path: String): InputStream? = try {
    open(path)
} catch (_: FileNotFoundException) {
    null
}
