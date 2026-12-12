package io.github.beyondwin.fixthis.mcp.session

import io.github.beyondwin.fixthis.compose.core.model.FixThisNode
import io.github.beyondwin.fixthis.compose.core.model.FixThisRect
import io.github.beyondwin.fixthis.compose.core.model.IdentityHint
import io.github.beyondwin.fixthis.compose.core.model.TargetEvidence
import io.github.beyondwin.fixthis.compose.core.model.TargetKind
import io.github.beyondwin.fixthis.compose.core.model.TreeKind
import io.github.beyondwin.fixthis.compose.core.target.TargetEvidenceFactory
import io.github.beyondwin.fixthis.compose.core.target.TargetEvidenceInput
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDto
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationTargetDto
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotDto
import io.github.beyondwin.fixthis.mcp.session.dto.SnapshotRootDto
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackTargetCorrespondence
import io.github.beyondwin.fixthis.mcp.session.verification.FeedbackTargetCorrespondenceEvaluator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedbackTargetCorrespondenceEvaluatorTest {
    private val evaluator = FeedbackTargetCorrespondenceEvaluator()

    @Test
    fun emptyNearbyContextDoesNotReadEverySiblingForEveryCandidate() {
        var reads = 0
        val labels = object : AbstractList<String>() {
            override val size = 1
            override fun get(index: Int): String {
                reads++
                return "Assign"
            }
        }
        val nodes = Array(100) { node("node-$it", "Button", labels) }
        val result = evaluator.evaluate(item(nodes.last()), screenWith(*nodes))
        assertEquals(FeedbackTargetCorrespondence.LOW, result.confidence)
        assertTrue(reads < nodes.size * 5, "expected linear label reads, got $reads")
    }

    @Test
    fun deletedOrReorderedAssignAndDuplicateTagsCannotPass() {
        for (tag in listOf(null, "assign", "comp:Assign:primary")) {
            val first = node("first", "Button", listOf("Assign"), testTag = tag, bounds = FixThisRect(0f, 0f, 100f, 50f))
            val second = first.copy(uid = "second", boundsInWindow = FixThisRect(0f, 300f, 100f, 350f))
            val evidence = TargetEvidenceFactory.build(TargetEvidenceInput(TargetKind.NODE, second, listOf(first, second), emptyList()))
            val saved = item(second).copy(targetEvidence = evidence)
            assertEquals(2, evidence.occurrence?.selectedOrdinal)
            val replacement = first.copy(boundsInWindow = second.boundsInWindow)
            for (screen in listOf(screenWith(first), screenWith(replacement, second.copy(boundsInWindow = first.boundsInWindow)))) {
                val result = evaluator.evaluate(saved, screen)
                assertEquals(FeedbackTargetCorrespondence.LOW, result.confidence)
                assertNull(result.matchedNode)
            }
        }
    }

    @Test
    fun changedListContextAndRoleOnlyLegacyEvidenceNeedReviewButUniqueTagCanMove() {
        val button = node("a", "Button", listOf("Assign"))
        val old = item(button).copy(nearbyNodes = listOf(node("old", text = listOf("Team A"))))
        val otherList = screenWith(button, node("new", text = listOf("Team B")))
        assertEquals(FeedbackTargetCorrespondence.LOW, evaluator.evaluate(old, otherList).confidence)
        assertEquals(FeedbackTargetCorrespondence.LOW, evaluator.evaluate(item(button.copy(text = emptyList())), otherList).confidence)
        val tagged = button.copy(testTag = "unique")
        val moved = tagged.copy(uid = "b", text = listOf("Assigned"), boundsInWindow = FixThisRect(0f, 300f, 100f, 350f))
        assertEquals(FeedbackTargetCorrespondence.HIGH, evaluator.evaluate(item(tagged), screenWith(moved)).confidence)
        assertEquals(FeedbackTargetCorrespondence.LOW, evaluator.evaluate(item(tagged), screenWith(tagged, moved)).confidence)
    }

    @Test
    fun genericNeighborCannotMaskChangedListOrReplacementLabel() {
        val button = node("a", "Button", listOf("Assign"))
        val common = node("save", text = listOf("Save"))
        val team = node("team", text = listOf("Team A"))
        val saved = item(button).copy(nearbyNodes = listOf(team, common))
        val header = button.copy(testTag = "comp:StudioHeader:root")
        val sharedHeader = item(header).copy(nearbyNodes = listOf(team))
        assertEquals(FeedbackTargetCorrespondence.LOW, evaluator.evaluate(sharedHeader, screenWith(header, common)).confidence)
        val changed = screenWith(button, common, team.copy(text = listOf("Team B")))
        val replacement = screenWith(button.copy(text = listOf("Delete")), common, team)
        for (screen in listOf(changed, replacement)) {
            assertEquals(FeedbackTargetCorrespondence.LOW, evaluator.evaluate(saved, screen).confidence)
        }
        assertEquals(FeedbackTargetCorrespondence.MEDIUM, evaluator.evaluate(saved, screenWith(button, common, team)).confidence)
    }

    @Test
    fun uniqueComponentTagSurvivesRenameUnlessItsSurroundingsConflict() {
        val original = node("a", "Button", listOf("Pay now"), testTag = "comp:CheckoutButton:primary")
        val evidence = TargetEvidenceFactory.build(TargetEvidenceInput(TargetKind.NODE, original, listOf(original), emptyList()))
        val selected = item(original).copy(targetEvidence = evidence)
        val changed = original.copy(uid = "b", text = listOf("Complete order"))
        val moved = changed.copy(boundsInWindow = FixThisRect(0f, 300f, 100f, 350f))
        for (candidate in listOf(changed, moved)) {
            assertEquals(FeedbackTargetCorrespondence.HIGH, evaluator.evaluate(selected, screenWith(candidate)).confidence)
        }
        val inAnotherList = selected.copy(nearbyNodes = listOf(node("team", text = listOf("Team A"))))
        assertEquals(FeedbackTargetCorrespondence.LOW, evaluator.evaluate(inAnotherList, screenWith(changed)).confidence)
        assertEquals(FeedbackTargetCorrespondence.LOW, evaluator.evaluate(selected, screenWith(changed, original)).confidence)
    }

    @Test
    fun matchingStableTagIsHighAndRoleTextFallbackIsMedium() {
        assertEquals(
            FeedbackTargetCorrespondence.HIGH,
            evaluator.evaluate(itemWithTag("pay"), screenWithTag("pay")).confidence,
        )
        assertEquals(
            FeedbackTargetCorrespondence.MEDIUM,
            evaluator.evaluate(
                itemWithRoleText("Button", "Pay now"),
                screenWithRoleText("Button", "Pay now"),
            ).confidence,
        )
    }

    @Test
    fun componentNameAloneCannotProveIdentity() {
        val item = itemWithRoleText("Button", "Pay now").copy(
            targetEvidence = TargetEvidence(
                identityHint = IdentityHint(
                    composableNameHint = "CheckoutButton",
                    variantHint = "primary",
                ),
            ),
        )
        val current = screenWith(
            node(
                uid = "current-node",
                role = "Button",
                text = listOf("Complete order"),
                testTag = "comp:CheckoutButton:primary",
            ),
        )

        assertEquals(FeedbackTargetCorrespondence.LOW, evaluator.evaluate(item, current).confidence)
    }

    @Test
    fun roleIncompatibleStableTagAndIdentityCandidatesDoNotMatch() {
        val tagged = evaluator.evaluate(
            itemWithTag("pay"),
            screenWith(node(uid = "wrong-role-tag", role = "Text", testTag = "pay")),
        )
        val identityItem = itemWithRoleText("Button", "Pay now").copy(
            targetEvidence = TargetEvidence(
                identityHint = IdentityHint(
                    composableNameHint = "CheckoutButton",
                    variantHint = "primary",
                ),
            ),
        )
        val identity = evaluator.evaluate(
            identityItem,
            screenWith(
                node(
                    uid = "wrong-role-identity",
                    role = "Text",
                    testTag = "comp:CheckoutButton:primary",
                ),
            ),
        )

        assertEquals(FeedbackTargetCorrespondence.NONE, tagged.confidence)
        assertEquals(FeedbackTargetCorrespondence.NONE, identity.confidence)
    }

    @Test
    fun mergedAndUnmergedNodesDeduplicateByRootTreeAndUid() {
        val baseline = node(uid = "baseline", role = "Button", testTag = "pay")
        val duplicateFirst = node(uid = "same", role = "Text", testTag = "pay")
        val duplicateSecond = node(uid = "same", role = "Button", testTag = "pay")
        val mergedOnly = SnapshotDto(
            screenId = "merged-only",
            capturedAtEpochMillis = 3L,
            displayName = "Checkout",
            roots = listOf(
                SnapshotRootDto(
                    rootIndex = 0,
                    boundsInWindow = FixThisRect(0f, 0f, 500f, 500f),
                    mergedNodes = listOf(duplicateFirst, duplicateSecond),
                ),
            ),
        )
        val withDistinctUnmerged = mergedOnly.copy(
            roots = listOf(
                mergedOnly.roots.single().copy(
                    unmergedNodes = listOf(duplicateSecond.copy(treeKind = TreeKind.UNMERGED)),
                ),
            ),
        )

        assertEquals(FeedbackTargetCorrespondence.NONE, evaluator.evaluate(item(baseline), mergedOnly).confidence)
        assertEquals(
            FeedbackTargetCorrespondence.HIGH,
            evaluator.evaluate(item(baseline), withDistinctUnmerged).confidence,
        )
    }

    @Test
    fun nearbyContextWithRoleAndSpatialMatchIsMedium() {
        val baseline = node(uid = "baseline", role = "Button")
        val item = item(baseline).copy(
            nearbyNodes = listOf(node(uid = "baseline-context", text = listOf("Checkout total"))),
        )
        val current = screenWith(
            node(uid = "current", role = "Button"),
            node(
                uid = "current-context",
                text = listOf("Checkout total"),
                bounds = FixThisRect(115f, 10f, 215f, 60f),
            ),
        )

        assertEquals(FeedbackTargetCorrespondence.MEDIUM, evaluator.evaluate(item, current).confidence)
    }

    @Test
    fun partialEvidenceIsLowAndIncompatibleEvidenceIsNone() {
        val baseline = node(
            uid = "baseline",
            role = "Button",
            text = listOf("Pay now"),
            bounds = FixThisRect(0f, 0f, 100f, 50f),
        )
        val farSemanticMatch = node(
            uid = "far-match",
            role = "Button",
            text = listOf("Pay now"),
            bounds = FixThisRect(300f, 300f, 400f, 350f),
        )
        val incompatible = node(
            uid = "incompatible",
            role = "Text",
            text = listOf("Other"),
            bounds = FixThisRect(300f, 300f, 400f, 350f),
        )

        assertEquals(
            FeedbackTargetCorrespondence.LOW,
            evaluator.evaluate(item(baseline), screenWith(farSemanticMatch)).confidence,
        )
        assertEquals(
            FeedbackTargetCorrespondence.NONE,
            evaluator.evaluate(item(baseline), screenWith(incompatible)).confidence,
        )
    }

    @Test
    fun tiedEvidenceCannotIdentifyANodeByLexicalUid() {
        val baseline = node(
            uid = "baseline",
            role = "Button",
            text = listOf("Pay now", "Secure"),
            bounds = FixThisRect(10f, 10f, 110f, 60f),
        )
        val item = item(baseline)
        val current = screenWith(
            node(
                uid = "z-one-overlap",
                role = "Button",
                text = listOf("Pay now"),
                bounds = baseline.boundsInWindow,
            ),
            node(
                uid = "z-two-overlaps",
                role = "Button",
                text = listOf("Pay now", "Secure"),
                bounds = FixThisRect(20f, 10f, 120f, 60f),
            ),
            node(
                uid = "a-two-overlaps",
                role = "Button",
                text = listOf("Pay now", "Secure"),
                bounds = FixThisRect(20f, 10f, 120f, 60f),
            ),
        )

        assertNull(evaluator.evaluate(item, current).matchedNode)
    }

    @Test
    fun visualAreaRequiresManualReviewWithoutInventingNodeIdentity() {
        val item = item(node("baseline")).copy(
            target = AnnotationTargetDto.Area(FixThisRect(0f, 0f, 100f, 100f)),
            selectedNode = null,
        )

        val result = evaluator.evaluate(item, screenWith(node("current")))

        assertEquals(FeedbackTargetCorrespondence.LOW, result.confidence)
        assertNull(result.matchedNode)
        assertTrue("MANUAL_VISUAL_REVIEW_REQUIRED" in result.reasons)
    }

    @Test
    fun summariesOmitSensitiveAndPasswordText() {
        val baseline = node(
            uid = "baseline",
            role = "TextField",
            testTag = "secret",
            bounds = FixThisRect(0f, 0f, 100f, 50f),
        )
        listOf(
            node(
                uid = "sensitive",
                role = "TextField",
                testTag = "secret",
                text = listOf("sensitive value"),
                contentDescription = listOf("sensitive description"),
                isSensitive = true,
                bounds = baseline.boundsInWindow,
            ),
            node(
                uid = "password",
                role = "TextField",
                testTag = "secret",
                text = listOf("password value"),
                contentDescription = listOf("password description"),
                isPassword = true,
                bounds = baseline.boundsInWindow,
            ),
        ).forEach { privateNode ->
            val summary = evaluator.evaluate(item(baseline), screenWith(privateNode)).summary

            assertTrue(summary != null)
            assertTrue(summary.text.isEmpty())
            assertTrue(summary.contentDescriptions.isEmpty())
        }
    }

    @Test
    fun nonSensitiveSummaryLimitsEntriesAndCharacters() {
        val baseline = node(uid = "baseline", role = "Button", testTag = "tag")
        val current = node(
            uid = "current",
            role = "Button",
            testTag = "tag",
            text = List(6) { "  text-$it-${"x".repeat(300)}  " },
            contentDescription = List(6) { "  description-$it-${"y".repeat(300)}  " },
        )

        val summary = evaluator.evaluate(item(baseline), screenWith(current)).summary!!

        assertEquals(4, summary.text.size)
        assertEquals(4, summary.contentDescriptions.size)
        assertTrue(summary.text.all { it.length <= 256 && it == it.trim() })
        assertTrue(summary.contentDescriptions.all { it.length <= 256 && it == it.trim() })
    }

    private fun itemWithTag(tag: String): AnnotationDto {
        val selected = node(uid = "baseline", role = "Button", testTag = tag)
        return item(selected)
    }

    private fun screenWithTag(tag: String) = screenWith(
        node(uid = "current", role = "Button", testTag = tag),
    )

    private fun itemWithRoleText(role: String, text: String): AnnotationDto {
        val selected = node(uid = "baseline", role = role, text = listOf(text))
        return item(selected)
    }

    private fun screenWithRoleText(role: String, text: String) = screenWith(
        node(uid = "current", role = role, text = listOf(text)),
    )

    private fun item(selected: FixThisNode) = AnnotationDto(
        itemId = "item-1",
        screenId = "screen-1",
        createdAtEpochMillis = 1L,
        updatedAtEpochMillis = 2L,
        target = AnnotationTargetDto.Node(selected.uid, selected.boundsInWindow),
        selectedNode = selected,
        comment = "Fix it",
    )

    private fun screenWith(vararg nodes: FixThisNode) = SnapshotDto(
        screenId = "current-screen",
        capturedAtEpochMillis = 3L,
        displayName = "Checkout",
        roots = listOf(
            SnapshotRootDto(
                rootIndex = 0,
                boundsInWindow = FixThisRect(0f, 0f, 500f, 500f),
                mergedNodes = nodes.toList(),
                unmergedNodes = nodes.filter { it.treeKind == TreeKind.UNMERGED },
            ),
        ),
    )

    @Suppress("LongParameterList")
    private fun node(
        uid: String,
        role: String? = null,
        text: List<String> = emptyList(),
        contentDescription: List<String> = emptyList(),
        testTag: String? = null,
        isSensitive: Boolean = false,
        isPassword: Boolean = false,
        bounds: FixThisRect = FixThisRect(10f, 10f, 110f, 60f),
    ) = FixThisNode(
        uid = uid,
        composeNodeId = uid.hashCode(),
        rootIndex = 0,
        treeKind = TreeKind.MERGED,
        boundsInWindow = bounds,
        text = text,
        contentDescription = contentDescription,
        role = role,
        testTag = testTag,
        isSensitive = isSensitive,
        isPassword = isPassword,
    )
}
