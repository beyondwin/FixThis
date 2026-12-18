@file:Suppress("DEPRECATION")

package io.github.beyondwin.fixthis.compose.core.domain.ui

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS

@Deprecated(UNUSED_BY_FIXTHIS)
enum class SemanticsTreeKind {
    MERGED,
    UNMERGED,
}

@Deprecated(UNUSED_BY_FIXTHIS)
data class SemanticsNodeSnapshot(
    val uid: String,
    val composeNodeId: Int,
    val rootIndex: Int,
    val treeKind: SemanticsTreeKind,
    val boundsInWindow: DomainRect,
    val text: List<String> = emptyList(),
    val editableText: String? = null,
    val contentDescription: List<String> = emptyList(),
    val role: String? = null,
    val testTag: String? = null,
    val stateDescription: String? = null,
    val selected: Boolean? = null,
    val enabled: Boolean = true,
    val actions: List<String> = emptyList(),
    val isPassword: Boolean = false,
    val isSensitive: Boolean = false,
    val path: List<String> = emptyList(),
    val rawProperties: Map<String, String> = emptyMap(),
) {
    fun hasMeaningfulSemantic(): Boolean = text.isNotEmpty() ||
        editableText != null ||
        contentDescription.isNotEmpty() ||
        role != null ||
        testTag != null ||
        actions.isNotEmpty() ||
        stateDescription != null
}
