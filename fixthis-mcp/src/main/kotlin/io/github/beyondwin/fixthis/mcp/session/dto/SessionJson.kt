package io.github.beyondwin.fixthis.mcp.session.dto

import kotlinx.serialization.json.Json

/**
 * The format of `session.json`, `index.json`, and evidence manifests. Files written by older
 * versions must stay readable, so this does not follow the CLI's `fixThisJson`.
 */
internal val sessionJson: Json = Json {
    prettyPrint = true
    explicitNulls = false
    encodeDefaults = true
    ignoreUnknownKeys = true
}
