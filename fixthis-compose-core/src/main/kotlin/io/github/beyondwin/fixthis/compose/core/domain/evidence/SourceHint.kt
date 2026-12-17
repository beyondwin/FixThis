@file:Suppress("DEPRECATION")

package io.github.beyondwin.fixthis.compose.core.domain.evidence

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS

@Deprecated(UNUSED_BY_FIXTHIS)
enum class SourceHintConfidence {
    HIGH,
    MEDIUM,
    LOW,
    NONE,
}

@Deprecated(UNUSED_BY_FIXTHIS)
enum class SourceHintStrength {
    STRONG,
    MEDIUM,
    WEAK,
}

@Deprecated(UNUSED_BY_FIXTHIS)
enum class SourceHintRisk {
    AMBIGUOUS,
    SHARED_COMPONENT,
    TEXT_ONLY,
    NEARBY_ONLY,
    ACTIVITY_ONLY,
    ARBITRARY_LITERAL,
    AREA_SELECTION,
    UNTYPED_FALLBACK,
}

@Deprecated(UNUSED_BY_FIXTHIS)
data class SourceHintLocation(
    val file: String,
    val line: Int? = null,
    val mostLikely: Boolean = false,
    val recommendedEditSite: Boolean = false,
)

@Deprecated(UNUSED_BY_FIXTHIS)
data class SourceHint(
    val file: String,
    val repoFile: String? = null,
    val line: Int? = null,
    val score: Double,
    val matchedTerms: List<String> = emptyList(),
    val matchReasons: List<String> = emptyList(),
    val confidence: SourceHintConfidence,
    val ranking: Int? = null,
    val scoreMargin: Double? = null,
    val evidenceStrength: SourceHintStrength? = null,
    val riskFlags: List<SourceHintRisk> = emptyList(),
    val caution: String? = null,
    val stale: Boolean? = null,
    val staleReason: String? = null,
    val ownerComposable: String? = null,
    val callSites: List<SourceHintLocation> = emptyList(),
)
