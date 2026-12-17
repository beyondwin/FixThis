@file:Suppress("DEPRECATION")

package io.github.beyondwin.fixthis.compose.core.format

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS
import io.github.beyondwin.fixthis.compose.core.model.FixThisAnnotation
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Deprecated(UNUSED_BY_FIXTHIS)
object FixThisJsonFormatter {
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        prettyPrint = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun format(annotation: FixThisAnnotation): String = json.encodeToString(annotation)
}
