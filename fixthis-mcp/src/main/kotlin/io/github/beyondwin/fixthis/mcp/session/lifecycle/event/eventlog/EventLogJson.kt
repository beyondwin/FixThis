package io.github.beyondwin.fixthis.mcp.session.lifecycle.event.eventlog

import kotlinx.serialization.json.Json

/** The format of the `.jsonl` event files. Unlike `session.json`, it writes nulls and keeps each event on one line. */
internal val eventLogJson: Json = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}
