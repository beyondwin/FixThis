package io.github.beyondwin.fixthis.mcp.compat

import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDto
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotDto
import io.github.beyondwin.fixthis.mcp.session.handoff.FeedbackHandoffBatch
import io.github.beyondwin.fixthis.mcp.session.runtime.RuntimeEvidenceAttachment
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackVerificationReceiptDto
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Keeps `docs/reference/output-schema.md` equal to the serialized models and the recorded responses. */
@OptIn(ExperimentalSerializationApi::class)
class OutputSchemaDocumentationTest {
    private val document = File("../docs/reference/output-schema.md").readText()

    @Test
    fun fieldTablesMatchTheSerializedModels() {
        val models = mapOf(
            "## Feedback Session Schema" to SessionDto.serializer().descriptor,
            "## Captured Screen Schema" to SnapshotDto.serializer().descriptor,
            "## Feedback Item Schema" to AnnotationDto.serializer().descriptor,
            "## Feedback Verification Receipt Schema" to FeedbackVerificationReceiptDto.serializer().descriptor,
            "### `runtimeEvidence`" to RuntimeEvidenceAttachment.serializer().descriptor,
            "## Feedback Handoff Batch" to FeedbackHandoffBatch.serializer().descriptor,
        )

        models.forEach { (heading, descriptor) ->
            assertEquals(descriptor.fieldGroups(), documentedFieldGroups(heading), heading)
        }
    }

    @Test
    fun responsesAddOnlyTheDocumentedItemField() {
        val saved = SessionDto.serializer().descriptor.fieldGroups().values.flatten().toSet()
        val savedItem = AnnotationDto.serializer().descriptor.fieldGroups().values.flatten().toSet()

        listOf("read-default.json", "read-include-all.json", "http-session.json").forEach { name ->
            val response = recorded(name)
            assertEquals(emptySet(), response.keys - saved, name)
            assertEquals(setOf("staleAfterHandoff"), response.entryKeys("items") - savedItem, name)
        }
    }

    @Test
    fun summariesMatchTheDocumentedFields() {
        listOf("list-sessions.json", "http-sessions.json").forEach { name ->
            assertEquals(listedFields("`sessions[]` fields:"), recorded(name).entryKeys("sessions"), name)
        }
        val queue = recorded("list-feedback.json")
        assertEquals(listedFields("`fixthis_list_feedback` fields:"), queue.keys)
        assertEquals(listedFields("`items[]` fields:"), queue.entryKeys("items"))
    }

    private fun SerialDescriptor.fieldGroups(): Map<String, Set<String>> {
        val groups = (0 until elementsCount).groupBy(
            keySelector = { index ->
                when {
                    getElementDescriptor(index).isNullable -> "Nullable"
                    isElementOptional(index) -> "Defaulted"
                    else -> "Required"
                }
            },
            valueTransform = ::getElementName,
        )
        return listOf("Required", "Defaulted", "Nullable").associateWith { groups[it].orEmpty().toSet() }
    }

    private fun documentedFieldGroups(heading: String): Map<String, Set<String>> {
        val section = document.substringAfter("\n$heading\n").substringBefore("\n#")
        return listOf("Required", "Defaulted", "Nullable").associateWith { group ->
            names(section.substringAfter("| $group |").substringBefore("\n"))
        }
    }

    private fun listedFields(label: String): Set<String> = names(document.substringAfter("\n$label").substringBefore(".\n"))

    private fun names(text: String): Set<String> = Regex("`([A-Za-z]+)`").findAll(text).map { it.groupValues[1] }.toSet()

    private fun recorded(name: String): JsonObject = Json.parseToJsonElement(File("src/test/resources/compat/v1.6.0/expected/$name").readText()).jsonObject

    private fun JsonObject.entryKeys(field: String): Set<String> = getValue(field).jsonArray.flatMap { it.jsonObject.keys }.toSet()
}
