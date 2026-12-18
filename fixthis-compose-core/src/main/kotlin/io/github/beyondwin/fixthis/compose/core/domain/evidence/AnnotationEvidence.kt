@file:Suppress("DEPRECATION")

package io.github.beyondwin.fixthis.compose.core.domain.evidence

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS

@Deprecated(UNUSED_BY_FIXTHIS)
data class AnnotationEvidence(
    val identity: IdentityEvidence? = null,
    val occurrence: OccurrenceEvidence? = null,
    val source: SourceEvidence? = null,
    val quality: EvidenceQuality = EvidenceQuality.BASIC,
    val screenshotKinds: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
)

@Deprecated(UNUSED_BY_FIXTHIS)
data class IdentityEvidence(
    val composableNameHint: String? = null,
    val variantHint: String? = null,
    val stableLabel: String? = null,
    val source: IdentityEvidenceSource = IdentityEvidenceSource.NONE,
    val confidence: IdentityEvidenceConfidence = IdentityEvidenceConfidence.LOW,
)

@Deprecated(UNUSED_BY_FIXTHIS)
enum class IdentityEvidenceSource {
    TEST_TAG_CONVENTION,
    SEMANTICS,
    NONE,
}

@Deprecated(UNUSED_BY_FIXTHIS)
enum class IdentityEvidenceConfidence {
    HIGH,
    MEDIUM,
    LOW,
}

@Deprecated(UNUSED_BY_FIXTHIS)
enum class EvidenceQuality {
    BASIC,
    STRUCTURED,
}

@Deprecated(UNUSED_BY_FIXTHIS)
data class OccurrenceEvidence(
    val basis: String = "captured_merged_semantics_nodes",
    val signatureType: OccurrenceSignatureType,
    val signatureValue: String,
    val count: Int,
    val selectedOrdinal: Int,
)

@Deprecated(UNUSED_BY_FIXTHIS)
enum class OccurrenceSignatureType {
    IDENTITY_HINT,
    TEST_TAG,
    ROLE_PLUS_TEXT,
    ROLE_PLUS_CONTENT_DESCRIPTION,
}

@Deprecated(UNUSED_BY_FIXTHIS)
data class SourceEvidence(
    val topCandidate: SourceHintSummary? = null,
    val reasonSummary: List<String> = emptyList(),
    val caution: String? = null,
)

@Deprecated(UNUSED_BY_FIXTHIS)
data class SourceHintSummary(
    val file: String,
    val line: Int? = null,
    val confidence: SourceHintConfidence,
)
