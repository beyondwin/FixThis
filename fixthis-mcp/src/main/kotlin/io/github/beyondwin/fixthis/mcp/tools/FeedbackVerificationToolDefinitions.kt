package io.github.beyondwin.fixthis.mcp.tools

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val RESOLVE_FEEDBACK_DESCRIPTION =
    "Mark a feedback item as resolved, needing clarification, or not fixed. " +
        "Call this after claiming an item with fixthis_claim_feedback and finishing the work, " +
        "when the user has asked for an outcome to be recorded. " +
        "Status must be one of resolved, needs_clarification, wont_fix."
private const val VERIFY_FEEDBACK_DESCRIPTION =
    "Verify one claimed feedback item against the current debug app and persist a bounded receipt. " +
        "The item must be sent and in_progress, and its session open. " +
        "The receipt's verdict is pass, warn, or fail; pass needs at least one assertion, a matched target, " +
        "a compatible screen, and an up-to-date install. " +
        "This never resolves the item automatically."
private const val MAX_VERIFICATION_ASSERTIONS = 8
private const val MAX_ASSERTION_VALUE_LENGTH = 256
private const val MAX_ASSERTION_ROLE_LENGTH = 64

internal fun verifyFeedbackToolDefinition(): ToolDefinition = ToolDefinition(
    name = "fixthis_verify_feedback",
    description = VERIFY_FEEDBACK_DESCRIPTION,
    inputSchema = objectSchema(
        "sessionId" to stringProperty(SESSION_ID_DESCRIPTION),
        "itemId" to stringProperty("Claimed feedback item id to verify."),
        "assertions" to assertionArraySchema(),
        required = listOf("itemId"),
    ),
)

internal fun resolveFeedbackToolDefinition(): ToolDefinition = ToolDefinition(
    name = "fixthis_resolve_feedback",
    description = RESOLVE_FEEDBACK_DESCRIPTION,
    inputSchema = objectSchema(
        "sessionId" to stringProperty(SESSION_ID_DESCRIPTION),
        "itemId" to stringProperty("Feedback item id to update."),
        "status" to enumStringProperty(
            description = "Outcome to record.",
            values = listOf("resolved", "needs_clarification", "wont_fix"),
        ),
        "summary" to stringProperty("Agent summary shown in the console."),
        "verificationReceiptId" to stringProperty(
            "Optional latest PASS or WARN receipt to link when status is resolved.",
        ),
        required = listOf("itemId", "status"),
    ),
)

private fun assertionArraySchema(): JsonObject = buildJsonObject {
    put("type", "array")
    put(
        "description",
        "Checks evaluated against the item's matched target, not the whole screen. " +
            "Without any, the verdict is at most warn.",
    )
    put("maxItems", MAX_VERIFICATION_ASSERTIONS)
    putJsonObject("items") {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("kind") {
                put("type", "string")
                put(
                    "description",
                    "text_present and text_absent look for value on the target; " +
                        "target_present checks that the target is found.",
                )
                putJsonArray("enum") {
                    add(JsonPrimitive("text_present"))
                    add(JsonPrimitive("text_absent"))
                    add(JsonPrimitive("target_present"))
                }
            }
            putJsonObject("value") {
                put("type", "string")
                put(
                    "description",
                    "Case-sensitive substring of the target's text, editable text, content description, " +
                        "or state description. Required for text_present and text_absent; " +
                        "not accepted for target_present.",
                )
                put("maxLength", MAX_ASSERTION_VALUE_LENGTH)
            }
            putJsonObject("role") {
                put("type", "string")
                put(
                    "description",
                    "Optional exact semantic role of the target, such as Button. " +
                        "A different role fails the assertion, including text_absent.",
                )
                put("maxLength", MAX_ASSERTION_ROLE_LENGTH)
            }
        }
        putJsonArray("required") { add(JsonPrimitive("kind")) }
        put("additionalProperties", false)
    }
}
