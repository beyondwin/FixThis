package io.github.beyondwin.fixthis.mcp.tools

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class McpToolDocumentationTest {
    @Test
    fun referenceNamesExactlyTheRegisteredTools() {
        val registered = McpToolRegistry.listTools().jsonArray
            .map { it.jsonObject.getValue("name").jsonPrimitive.content }
            .toSet()
        val reference = File("../docs/reference/mcp-tools.md").readText()
        fun names(pattern: String) = Regex(pattern, RegexOption.MULTILINE).findAll(reference).map { it.groupValues[1] }.toSet()

        assertEquals(registered, names("^`(fixthis_[a-z_]+)` — "), "Each tool needs its own entry")
        assertEquals(emptySet(), names("`(fixthis_[a-z_]+)`") - registered, "The page names a tool that does not exist")
    }
}
