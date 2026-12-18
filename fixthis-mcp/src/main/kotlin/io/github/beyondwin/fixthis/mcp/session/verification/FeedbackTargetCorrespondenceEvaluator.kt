package io.github.beyondwin.fixthis.mcp.session.verification

import io.github.beyondwin.fixthis.compose.core.identity.TestTagConvention
import io.github.beyondwin.fixthis.compose.core.model.FixThisNode
import io.github.beyondwin.fixthis.compose.core.model.FixThisRect
import io.github.beyondwin.fixthis.compose.core.model.TreeKind
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDto
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationTargetDto
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotDto

private const val MAX_SUMMARY_ENTRIES = 4
private const val MAX_ENTRY_LENGTH = 256
private const val NEARBY_DISTANCE_MULTIPLIER = 2f

private fun FixThisNode.semanticStrings(): Set<String> {
    if (isSensitive || isPassword) return emptySet()
    return buildList {
        addAll(text)
        editableText?.let(::add)
        addAll(contentDescription)
        stateDescription?.let(::add)
    }
        .map(String::trim)
        .filter(String::isNotBlank)
        .toSet()
}

private fun FixThisNode.nodeKey(): Triple<Int, TreeKind, String> = Triple(rootIndex, treeKind, uid)

private fun FixThisNode.toBoundedSummary(
    confidence: FeedbackTargetCorrespondence,
): MatchedTargetSummaryDto {
    val redactText = isSensitive || isPassword
    return MatchedTargetSummaryDto(
        confidence = confidence,
        nodeUid = uid,
        role = role?.trim()?.take(MAX_ENTRY_LENGTH),
        text = if (redactText) emptyList() else text.boundedEntries(),
        contentDescriptions = if (redactText) emptyList() else contentDescription.boundedEntries(),
        boundsInWindow = boundsInWindow,
    )
}

private fun List<String>.boundedEntries(): List<String> = asSequence()
    .map(String::trim)
    .filter(String::isNotBlank)
    .take(MAX_SUMMARY_ENTRIES)
    .map { it.take(MAX_ENTRY_LENGTH) }
    .toList()

private fun FixThisRect.intersectionOverUnion(other: FixThisRect): Double {
    val intersectionWidth = (minOf(right, other.right) - maxOf(left, other.left)).coerceAtLeast(0f)
    val intersectionHeight = (minOf(bottom, other.bottom) - maxOf(top, other.top)).coerceAtLeast(0f)
    val intersectionArea = intersectionWidth * intersectionHeight
    val unionArea = area + other.area - intersectionArea
    return if (unionArea > 0f) (intersectionArea / unionArea).toDouble() else 0.0
}

private fun FixThisRect.isNear(other: FixThisRect): Boolean {
    val horizontalGap = maxOf(0f, maxOf(left, other.left) - minOf(right, other.right))
    val verticalGap = maxOf(0f, maxOf(top, other.top) - minOf(bottom, other.bottom))
    val referenceSize = maxOf(width, height, other.width, other.height, 1f)
    return horizontalGap <= referenceSize * NEARBY_DISTANCE_MULTIPLIER &&
        verticalGap <= referenceSize * NEARBY_DISTANCE_MULTIPLIER
}

internal data class FeedbackTargetCorrespondenceResult(
    val confidence: FeedbackTargetCorrespondence,
    val matchedNode: FixThisNode?,
    val reasons: List<String>,
    val summary: MatchedTargetSummaryDto?,
)

internal class FeedbackTargetCorrespondenceEvaluator {
    fun evaluate(
        item: AnnotationDto,
        currentScreen: SnapshotDto,
        baselineScreen: SnapshotDto? = null,
    ): FeedbackTargetCorrespondenceResult = when (item.target) {
        is AnnotationTargetDto.Area ->
            FeedbackTargetCorrespondenceResult(
                confidence = FeedbackTargetCorrespondence.LOW,
                matchedNode = null,
                reasons = listOf(MANUAL_VISUAL_REVIEW_REQUIRED),
                summary = MatchedTargetSummaryDto(
                    confidence = FeedbackTargetCorrespondence.LOW,
                    boundsInWindow = item.target.boundsInWindow,
                ),
            )

        is AnnotationTargetDto.Node -> evaluateNodeTarget(item, currentScreen, baselineScreen)
    }

    private fun evaluateNodeTarget(
        item: AnnotationDto,
        currentScreen: SnapshotDto,
        baselineScreen: SnapshotDto?,
    ): FeedbackTargetCorrespondenceResult {
        val baseline = item.selectedNode ?: return ambiguous()
        return matchNode(item, baseline, currentScreen, baselineScreen)
    }

    private fun matchNode(
        item: AnnotationDto,
        baseline: FixThisNode,
        currentScreen: SnapshotDto,
        baselineScreen: SnapshotDto?,
    ): FeedbackTargetCorrespondenceResult {
        val candidates = currentScreen.flattenedNodes()
        val semantics = baseline.semanticStrings()
        val nearby = item.nearbyNodes.flatMapTo(linkedSetOf()) { it.semanticStrings() } - semantics
        val context = CorrespondenceContext(
            baseline,
            item.target.boundsInWindow,
            semantics,
            baseline.path.dropLast(1),
            TestTagConvention.parse(baseline.testTag) != null,
            indexNeighbors(nearby, candidates),
        )
        // Prefer the original semantics tree. Merged and unmerged snapshots may mirror a control.
        val scored = candidates.map { scoreCandidate(context, it) }
            .filter { it.match.confidence != FeedbackTargetCorrespondence.NONE }
        val preferred = scored.filter { it.node.treeKind == baseline.treeKind }.ifEmpty { scored }
        val ranked = preferred.sortedWith(CANDIDATE_COMPARATOR)
        val best = ranked.firstOrNull() ?: return FeedbackTargetCorrespondenceResult(
            confidence = FeedbackTargetCorrespondence.NONE,
            matchedNode = null,
            reasons = listOf(TARGET_NOT_FOUND),
            summary = null,
        )
        val occurrence = item.targetEvidence?.occurrence
        val repeated = occurrence?.let { it.count != 1 || it.selectedOrdinal != 1 } == true ||
            baselineScreen?.flattenedNodes()?.any {
                it.treeKind == baseline.treeKind && it.nodeKey() != baseline.nodeKey() && context.sameControlLabel(it)
            } == true
        val uncertain = repeated ||
            ranked.drop(1).any {
                CANDIDATE_COMPARATOR.compare(best, it) == 0 || context.sameControlLabel(it.node)
            }
        return if (uncertain || best.match.confidence == FeedbackTargetCorrespondence.LOW) ambiguous() else matchedResult(best)
    }

    private fun indexNeighbors(nearby: Set<String>, candidates: List<FixThisNode>): Map<String, List<FixThisNode>> {
        val neighbors = nearby.associateWith { mutableListOf<FixThisNode>() }
        if (neighbors.isNotEmpty()) {
            for (node in candidates) {
                for (label in node.semanticStrings()) neighbors[label]?.add(node)
            }
        }
        return neighbors
    }

    private fun ambiguous() = FeedbackTargetCorrespondenceResult(
        confidence = FeedbackTargetCorrespondence.LOW,
        matchedNode = null,
        reasons = listOf(TARGET_LOW_CONFIDENCE),
        summary = null,
    )

    private fun matchedResult(best: ScoredCandidate): FeedbackTargetCorrespondenceResult = FeedbackTargetCorrespondenceResult(
        confidence = best.match.confidence,
        matchedNode = best.node,
        reasons = listOf(best.match.reason),
        summary = best.node.toBoundedSummary(best.match.confidence),
    )

    private fun scoreCandidate(
        context: CorrespondenceContext,
        candidate: FixThisNode,
    ): ScoredCandidate {
        val exactSemanticOverlapCount = candidate.semanticStrings().count(context.semantics::contains)
        val intersectionOverUnion = context.targetBounds.intersectionOverUnion(candidate.boundsInWindow)
        val match = if (context.compatible(candidate)) {
            context.matchCompatible(candidate, intersectionOverUnion, exactSemanticOverlapCount)
        } else {
            MatchResult(FeedbackTargetCorrespondence.NONE, TARGET_NOT_FOUND)
        }
        return ScoredCandidate(candidate, match, exactSemanticOverlapCount, intersectionOverUnion)
    }

    private fun SnapshotDto.flattenedNodes(): List<FixThisNode> = roots
        .asSequence()
        .flatMap { root ->
            sequence {
                root.mergedNodes.forEach { yield(it.copy(rootIndex = root.rootIndex, treeKind = TreeKind.MERGED)) }
                root.unmergedNodes.forEach { yield(it.copy(rootIndex = root.rootIndex, treeKind = TreeKind.UNMERGED)) }
            }
        }
        .distinctBy { it.nodeKey() }
        .toList()

    private data class ScoredCandidate(
        val node: FixThisNode,
        val match: MatchResult,
        val exactSemanticOverlapCount: Int,
        val intersectionOverUnion: Double,
    )

    private data class CorrespondenceContext(
        val baselineNode: FixThisNode,
        val targetBounds: FixThisRect,
        val semantics: Set<String>,
        val parent: List<String>,
        val componentTag: Boolean,
        val neighbors: Map<String, List<FixThisNode>>,
    ) {
        fun compatible(candidate: FixThisNode): Boolean {
            val roleMatches = baselineNode.role == null || baselineNode.role == candidate.role
            return roleMatches && (baselineNode.testTag.isNullOrBlank() || baselineNode.testTag == candidate.testTag)
        }

        fun hasNeighbor(candidate: FixThisNode): Boolean = neighbors.isNotEmpty() &&
            neighbors.values.all { matches ->
                matches.any {
                    it !== candidate &&
                        it.rootIndex == candidate.rootIndex &&
                        it.treeKind == candidate.treeKind &&
                        it.boundsInWindow.isNear(candidate.boundsInWindow)
                }
            }

        fun matchCompatible(candidate: FixThisNode, overlap: Double, sharedLabels: Int): MatchResult {
            val tagged = !baselineNode.testTag.isNullOrBlank()
            val contextMatches = (overlap > 0.0 || componentTag) && hasNeighbor(candidate)
            val parentChanged = parent.isNotEmpty() && parent != candidate.path.dropLast(1)
            val contextChanged = parentChanged || (neighbors.isNotEmpty() && !contextMatches)
            // A component tag can follow a rename, but it can also recur on a different list.
            return when {
                tagged && componentTag && contextChanged -> MatchResult(FeedbackTargetCorrespondence.LOW, TARGET_LOW_CONFIDENCE)
                tagged -> MatchResult(FeedbackTargetCorrespondence.HIGH, MATCHED_STABLE_TAG)
                else -> spatialMatch(overlap, sharedLabels, contextMatches, contextChanged)
            }
        }

        private fun spatialMatch(overlap: Double, sharedLabels: Int, contextMatches: Boolean, contextChanged: Boolean): MatchResult = when {
            overlap <= 0.0 && sharedLabels == 0 -> MatchResult(FeedbackTargetCorrespondence.NONE, TARGET_NOT_FOUND)

            overlap <= 0.0 || contextChanged ->
                MatchResult(FeedbackTargetCorrespondence.LOW, TARGET_LOW_CONFIDENCE)

            sharedLabels > 0 -> MatchResult(FeedbackTargetCorrespondence.MEDIUM, MATCHED_ROLE_SEMANTICS_SPATIAL)

            contextMatches && semantics.isEmpty() && baselineNode.role != null -> MatchResult(FeedbackTargetCorrespondence.MEDIUM, MATCHED_ROLE_SPATIAL_CONTEXT)

            else -> MatchResult(FeedbackTargetCorrespondence.LOW, TARGET_LOW_CONFIDENCE)
        }

        fun sameControlLabel(other: FixThisNode): Boolean = if (!baselineNode.testTag.isNullOrBlank()) {
            baselineNode.testTag == other.testTag
        } else {
            baselineNode.role == other.role && other.semanticStrings().any(semantics::contains)
        }
    }

    private data class MatchResult(
        val confidence: FeedbackTargetCorrespondence,
        val reason: String,
    )

    private companion object {
        const val MANUAL_VISUAL_REVIEW_REQUIRED = "MANUAL_VISUAL_REVIEW_REQUIRED"
        const val TARGET_NOT_FOUND = "TARGET_NOT_FOUND"
        const val TARGET_LOW_CONFIDENCE = "TARGET_LOW_CONFIDENCE"
        const val MATCHED_STABLE_TAG = "MATCHED_STABLE_TAG"
        const val MATCHED_ROLE_SEMANTICS_SPATIAL = "MATCHED_ROLE_SEMANTICS_SPATIAL"
        const val MATCHED_ROLE_SPATIAL_CONTEXT = "MATCHED_ROLE_SPATIAL_CONTEXT"
        val CONFIDENCE_RANK = mapOf(
            FeedbackTargetCorrespondence.HIGH to 3,
            FeedbackTargetCorrespondence.MEDIUM to 2,
            FeedbackTargetCorrespondence.LOW to 1,
            FeedbackTargetCorrespondence.NONE to 0,
        )

        val CANDIDATE_COMPARATOR =
            compareByDescending<ScoredCandidate> { CONFIDENCE_RANK.getValue(it.match.confidence) }
                .thenByDescending { it.exactSemanticOverlapCount }
                .thenByDescending { it.intersectionOverUnion }
    }
}
