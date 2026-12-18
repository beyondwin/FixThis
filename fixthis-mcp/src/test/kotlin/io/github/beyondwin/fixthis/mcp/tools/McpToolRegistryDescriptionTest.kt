package io.github.beyondwin.fixthis.mcp.tools

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class McpToolRegistryDescriptionTest {
    @Test
    fun everyToolParameterIsDescribed() {
        val undescribed = McpToolRegistry.listTools().flatMap { element ->
            val tool = element.jsonObject
            undescribedProperties(
                path = tool.getValue("name").jsonPrimitive.content,
                schema = tool.getValue("inputSchema").jsonObject,
            )
        }

        assertEquals(emptyList(), undescribed)
    }

    @Test
    fun currentScreenArgumentsThatAreNotReadSaySo() {
        val properties = McpToolRegistry.listTools()
            .map { it.jsonObject }
            .single { it.getValue("name").jsonPrimitive.content == "fixthis_get_current_screen" }
            .getValue("inputSchema").jsonObject
            .getValue("properties").jsonObject

        listOf("includeScreenshot", "includeSemantics", "maxNodes").forEach { name ->
            val description = properties.getValue(name).jsonObject.getValue("description").jsonPrimitive.content
            assertTrue(description.contains("currently has no effect"), "$name: $description")
        }
    }

    @Test
    fun closedValueSetsMatchWhatTheHandlersAccept() {
        val tools = McpToolRegistry.listTools().map { it.jsonObject }
            .associateBy { it.getValue("name").jsonPrimitive.content }
        fun enumOf(tool: String, property: String) = tools.getValue(tool)
            .getValue("inputSchema").jsonObject
            .getValue("properties").jsonObject
            .getValue(property).jsonObject
            .getValue("enum").jsonArray.map { it.jsonPrimitive.content }

        assertEquals(listOf("back", "tap", "swipe"), enumOf("fixthis_navigate_app", "action"))
        assertEquals(listOf("up", "down", "left", "right"), enumOf("fixthis_navigate_app", "direction"))
        assertEquals(listOf("resolved", "needs_clarification", "wont_fix"), enumOf("fixthis_resolve_feedback", "status"))
    }

    private fun undescribedProperties(path: String, schema: JsonObject): List<String> {
        val properties = schema["properties"]?.jsonObject.orEmpty()
        return properties.flatMap { (name, value) ->
            val property = value.jsonObject
            val propertyPath = "$path.$name"
            val missing = property["description"]?.jsonPrimitive?.content.isNullOrBlank()
            val nested = property["items"]?.jsonObject?.let { undescribedProperties(propertyPath, it) }.orEmpty()
            if (missing) listOf(propertyPath) + nested else nested
        }
    }
}
