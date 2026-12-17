package io.github.beyondwin.fixthis.mcp.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object McpToolRegistry {
    fun listTools(): JsonArray = buildJsonArray {
        ToolDefinitions.forEach { add(it.toJson()) }
    }

    fun listResources(): JsonArray = buildJsonArray {
        ResourceDefinitions.forEach { add(it.toJson()) }
    }
}

internal data class ToolDefinition(
    val name: String,
    val description: String,
    val inputSchema: JsonObject,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        put("inputSchema", inputSchema)
    }
}

private data class ResourceDefinition(
    val uri: String,
    val name: String,
    val description: String,
    val mimeType: String = "application/json",
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("uri", uri)
        put("name", name)
        put("mimeType", mimeType)
        put("description", description)
    }
}

private val ToolDefinitions = listOf(
    ToolDefinition(
        name = "fixthis_status",
        description = STATUS_DESCRIPTION,
        inputSchema = objectSchema(
            "packageName" to stringProperty(PACKAGE_NAME_DESCRIPTION),
        ),
    ),
    ToolDefinition(
        name = "fixthis_get_current_screen",
        description = GET_CURRENT_SCREEN_DESCRIPTION,
        inputSchema = objectSchema(
            "packageName" to stringProperty(PACKAGE_NAME_DESCRIPTION),
            "includeScreenshot" to booleanProperty(
                "Accepted but currently has no effect; no screenshot is returned.",
            ),
            "includeSemantics" to booleanProperty(
                "Accepted but currently has no effect; semantics nodes are always returned.",
            ),
            "maxNodes" to integerProperty(
                "Accepted but currently has no effect.",
            ),
        ),
    ),
    ToolDefinition(
        name = "fixthis_verify_ui_change",
        description = VERIFY_UI_CHANGE_DESCRIPTION,
        inputSchema = objectSchema(
            "packageName" to stringProperty(PACKAGE_NAME_DESCRIPTION),
            "expectedText" to stringProperty("Text expected to appear on the current screen."),
            "role" to stringProperty(
                "Optional label copied into matchingNodes. It does not filter the match or confirm the node's role.",
            ),
            required = listOf("expectedText"),
        ),
    ),
    ToolDefinition(
        name = "fixthis_open_feedback_console",
        description = OPEN_FEEDBACK_CONSOLE_DESCRIPTION,
        inputSchema = objectSchema(
            "packageName" to stringProperty(PACKAGE_NAME_DESCRIPTION),
            "sessionId" to stringProperty("Exact feedback session id to reopen."),
            "newSession" to booleanProperty(
                "Create a new session instead of resuming the current or latest persisted session. " +
                    "Ignored when sessionId is set.",
            ),
        ),
    ),
    ToolDefinition(
        name = "fixthis_list_feedback_sessions",
        description = LIST_FEEDBACK_SESSIONS_DESCRIPTION,
        inputSchema = objectSchema(
            "packageName" to stringProperty("Optional Android application id filter."),
            "includeClosed" to booleanProperty("Whether to include closed feedback sessions. Defaults to false."),
        ),
    ),
    ToolDefinition(
        name = "fixthis_capture_screen",
        description = CAPTURE_SCREEN_DESCRIPTION,
        inputSchema = objectSchema(
            "sessionId" to stringProperty(SESSION_ID_DESCRIPTION),
        ),
    ),
    ToolDefinition(
        name = "fixthis_navigate_app",
        description = NAVIGATE_APP_DESCRIPTION,
        inputSchema = objectSchema(
            "sessionId" to stringProperty(SESSION_ID_DESCRIPTION),
            "action" to enumStringProperty("Navigation action.", listOf("back", "tap", "swipe")),
            "x" to numberProperty("Tap x coordinate in window pixels. Required for tap."),
            "y" to numberProperty("Tap y coordinate in window pixels. Required for tap."),
            "direction" to enumStringProperty("Swipe direction. Required for swipe.", listOf("up", "down", "left", "right")),
            "distance" to numberProperty(
                "Optional swipe distance in pixels, greater than 0. Defaults to 60% of the shorter window side.",
            ),
            "captureAfter" to booleanProperty("Whether to capture a screen after navigation. Defaults to true."),
            required = listOf("action"),
        ),
    ),
    ToolDefinition(
        name = "fixthis_list_feedback",
        description = LIST_FEEDBACK_DESCRIPTION,
        inputSchema = objectSchema(
            "sessionId" to stringProperty(SESSION_ID_DESCRIPTION),
            "includeAll" to booleanProperty(
                "When true, return every item in the session instead of only SENT and unfinished items. " +
                    "Defaults to false.",
            ),
        ),
    ),
    ToolDefinition(
        name = "fixthis_read_feedback",
        description = READ_FEEDBACK_DESCRIPTION,
        inputSchema = objectSchema(
            "sessionId" to stringProperty(SESSION_ID_DESCRIPTION),
            "itemId" to stringProperty("Optional feedback item id to focus the returned payload."),
            "detailMode" to enumStringProperty(
                description = "Markdown detail level. Defaults to precise. " +
                    "JSON remains complete regardless of this value.",
                values = listOf("compact", "precise", "full"),
            ),
            "includeAll" to booleanProperty("If true, returns DRAFT and resolved items too."),
        ),
    ),
    verifyFeedbackToolDefinition(),
    resolveFeedbackToolDefinition(),
    ToolDefinition(
        name = "fixthis_claim_feedback",
        description = CLAIM_FEEDBACK_DESCRIPTION,
        inputSchema = objectSchema(
            "sessionId" to stringProperty(SESSION_ID_DESCRIPTION),
            "itemId" to stringProperty("Feedback item id to claim."),
            "agentNote" to stringProperty("Optional short note shown next to the item in the user's console."),
            required = listOf("itemId"),
        ),
    ),
    ToolDefinition(
        name = "fixthis_capture_runtime_evidence",
        description = CAPTURE_RUNTIME_EVIDENCE_DESCRIPTION,
        inputSchema = objectSchema(
            "sessionId" to stringProperty(SESSION_ID_DESCRIPTION),
            "itemId" to stringProperty("Feedback item id to attach evidence to."),
            "type" to enumStringProperty(
                description = "Runtime evidence type.",
                values = listOf("logcat_window", "frame_summary", "memory_summary", "trace_artifact"),
            ),
            "summary" to stringProperty(
                "Bounded evidence summary. Text past 240 characters is cut off. " +
                    "Do not include raw logs or trace payloads.",
            ),
            "artifactPath" to stringProperty(
                "Optional relative path to a local artifact. Must start with .fixthis/ and must not contain \"..\".",
            ),
            required = listOf("itemId", "type", "summary"),
        ),
    ),
    ToolDefinition(
        name = "fixthis_collect_runtime_evidence",
        description = COLLECT_RUNTIME_EVIDENCE_DESCRIPTION,
        inputSchema = objectSchema(
            "sessionId" to stringProperty(SESSION_ID_DESCRIPTION),
            "itemId" to stringProperty("Feedback item id to collect evidence for."),
            "preset" to enumStringProperty(
                description = "Allowlisted runtime evidence preset. baseline collects logs, memory, and frame data; " +
                    "logs, memory, and performance (frame data) collect one each.",
                values = listOf("baseline", "logs", "memory", "performance"),
            ),
            required = listOf("itemId", "preset"),
        ),
    ),
)

private val ResourceDefinitions = listOf(
    ResourceDefinition(
        "fixthis://session/current",
        "Current FixThis session",
        "Current bridge session and sidekick status.",
    ),
    ResourceDefinition("fixthis://screen/current", "Current FixThis screen", "Current inspected Compose screen."),
    ResourceDefinition(
        "fixthis://screenshot/latest/full.png",
        "Latest full screenshot",
        "Desktop-readable latest full screenshot artifact path.",
    ),
    ResourceDefinition(
        "fixthis://screenshot/latest/crop.png",
        "Latest crop screenshot",
        "Desktop-readable latest crop screenshot artifact path.",
    ),
    ResourceDefinition(
        "fixthis://source-index",
        "FixThis source index",
        "Source index availability reported by the sidekick bridge.",
    ),
)

internal fun objectSchema(
    vararg properties: Pair<String, JsonObject>,
    required: List<String> = emptyList(),
): JsonObject = buildJsonObject {
    put("type", "object")
    put(
        "properties",
        buildJsonObject {
            properties.forEach { (name, schema) -> put(name, schema) }
        },
    )
    if (required.isNotEmpty()) {
        put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
    }
    put("additionalProperties", false)
}

internal fun stringProperty(description: String): JsonObject = buildJsonObject {
    put("type", "string")
    put("description", description)
}

internal fun enumStringProperty(description: String, values: List<String>): JsonObject = buildJsonObject {
    put("type", "string")
    put("description", description)
    put("enum", buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
}

private fun booleanProperty(description: String): JsonObject = buildJsonObject {
    put("type", "boolean")
    put("description", description)
}

private fun integerProperty(description: String): JsonObject = buildJsonObject {
    put("type", "integer")
    put("description", description)
}

private fun numberProperty(description: String): JsonObject = buildJsonObject {
    put("type", "number")
    put("description", description)
}
