package io.github.beyondwin.fixthis.mcp.session

import io.github.beyondwin.fixthis.compose.core.format.DetailMode
import io.github.beyondwin.fixthis.compose.core.model.SelectionConfidence
import io.github.beyondwin.fixthis.mcp.session.dto.EditSurfaceRoleDto
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.handoff.CompactHandoffRenderer
import io.github.beyondwin.fixthis.mcp.session.handoff.FeedbackQueueFormatter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HandoffEvaluationCorpusTest {
    @Test
    fun corpusHasStableV06Coverage() {
        val corpus = HandoffEvaluationFixtures.loadCorpus()

        assertEquals(2, corpus.schemaVersion)
        assertEquals(
            listOf(
                "button-copy-call-site",
                "reusable-card-color",
                "spacing-layout",
                "visual-area-gap",
                "interop-risk",
                "interop-risk-with-compose-host",
                "ambiguous-repeated-text",
                "lazy-list-owner",
                "navigation-destination-owner",
                "custom-convention-owner",
                "strong-call-site-high",
                "strong-copy-high",
                "single-owner-component-high",
                "confident-layout-medium",
            ),
            corpus.cases.map { it.id },
        )
    }

    @Test
    fun v06CorpusMeetsEditSurfaceRegressionGate() {
        val failures = HandoffEvaluationFixtures.loadCorpus().cases.mapNotNull { case ->
            val item = HandoffEvaluationFixtures.annotationFor(case)
            val topRole = item.editSurfaceCandidates.firstOrNull()?.role
            val topFiles = item.sourceCandidates.take(3).map { it.file.substringAfterLast('/') }
            val highConfidence = item.editSurfaceCandidates.any { it.confidence == SelectionConfidence.HIGH }
            when {
                topRole != case.expectedRole ->
                    "${case.id}: expected role ${case.expectedRole}, got $topRole"

                case.expectedTop3Contains != null && topFiles.none { it == case.expectedTop3Contains } ->
                    "${case.id}: top-3 candidates did not include ${case.expectedTop3Contains}; got $topFiles"

                !case.allowHighConfidence && highConfidence ->
                    "${case.id}: weak case produced high-confidence edit surface"

                else -> null
            }
        }

        assertTrue(failures.isEmpty(), failures.joinToString(separator = "\n"))
    }

    @Test
    fun highConfidenceCasesPinExpectedOwnerAsTopCandidate() {
        val failures = HandoffEvaluationFixtures.loadCorpus().cases.mapNotNull { case ->
            if (case.targetType != "node") return@mapNotNull null
            if (!case.allowHighConfidence) return@mapNotNull null
            val ownerContains = case.correctness.ownerContains
            val topFile = case.sourceCandidates
                .maxByOrNull { it.score }
                ?.file
                ?.substringAfterLast('/')
                ?: return@mapNotNull "${case.id}: HIGH-eligible case has no source candidates"
            if (!topFile.contains(ownerContains.substringAfterLast('/'))) {
                "${case.id}: top-1 candidate $topFile does not match owner $ownerContains"
            } else {
                null
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString(separator = "\n"))
    }

    @Test
    fun corpusItemsRenderCompactHandoffWithoutDroppingRoles() {
        val corpus = HandoffEvaluationFixtures.loadCorpus()
        val items = corpus.cases.map { HandoffEvaluationFixtures.annotationFor(it) }
        val session = SessionDto(
            sessionId = "handoff-eval",
            packageName = "io.github.beyondwin.fixthis.sample",
            projectRoot = "/repo",
            createdAtEpochMillis = 1L,
            updatedAtEpochMillis = 1L,
            screens = corpus.cases.map { case ->
                HandoffEvaluationFixtures.screenFor(case)
            },
            items = items.mapIndexed { index, item -> item.copy(sequenceNumber = index + 1) },
        )

        val markdown = CompactHandoffRenderer.render(session)

        for (case in corpus.cases) {
            assertTrue(markdown.contains("role=${case.expectedRole.renderToken()}"), "Missing role for ${case.id}")
        }
        val compactPostureBudget = 10600 // baseline measured 2026-06-28 after role action guidance: 10336 chars
        assertTrue(
            markdown.length <= compactPostureBudget,
            "v0.6 corpus handoff is ${markdown.length} chars; budget is $compactPostureBudget",
        )
    }

    @Test
    fun corpusItemsWithEditSurfaceRolesRenderActionGuidance() {
        val corpus = HandoffEvaluationFixtures.loadCorpus()
        val items = corpus.cases.map { HandoffEvaluationFixtures.annotationFor(it) }
        val session = SessionDto(
            sessionId = "handoff-action-eval",
            packageName = "io.github.beyondwin.fixthis.sample",
            projectRoot = "/repo",
            createdAtEpochMillis = 1L,
            updatedAtEpochMillis = 1L,
            screens = corpus.cases.map { HandoffEvaluationFixtures.screenFor(it) },
            items = items.mapIndexed { index, item -> item.copy(sequenceNumber = index + 1) },
        )

        val markdown = CompactHandoffRenderer.render(session)
        val roleLines = markdown.lines().filter { it.trimStart().startsWith("editSurface:") && it.contains("role=") }
        val actionLines = markdown.lines().filter { it == "  action: " || it.startsWith("  action: ") }

        assertTrue(roleLines.isNotEmpty(), markdown)
        assertTrue(
            actionLines.size >= roleLines.size,
            "Expected at least one action line per role-bearing editSurface. roles=${roleLines.size}, actions=${actionLines.size}\n$markdown",
        )
    }

    @Test
    fun precise_renderingExposesPairedEditSurfacesForCorpusItems() {
        val corpus = HandoffEvaluationFixtures.loadCorpus()
        val itemsWithEditSurfaces = corpus.cases
            .map { HandoffEvaluationFixtures.annotationFor(it) }
            .filter { it.editSurfaceCandidates.isNotEmpty() }
        if (itemsWithEditSurfaces.isEmpty()) return
        val session = SessionDto(
            sessionId = "phase2-precise",
            packageName = "io.github.beyondwin.fixthis.sample",
            projectRoot = "/repo",
            createdAtEpochMillis = 1L,
            updatedAtEpochMillis = 1L,
            screens = corpus.cases.map { HandoffEvaluationFixtures.screenFor(it) },
            items = itemsWithEditSurfaces.mapIndexed { idx, item -> item.copy(sequenceNumber = idx + 1) },
        )
        val md = FeedbackQueueFormatter.toMarkdown(session, DetailMode.PRECISE)
        for (item in itemsWithEditSurfaces) {
            val top = item.editSurfaceCandidates.first()
            assertTrue(
                md.contains(top.file),
                "PRECISE must surface edit-surface file ${top.file} for item ${item.itemId}\n$md",
            )
        }
    }

    @Test
    fun corpusItemsRenderBoundaryGuidanceWhenExpected() {
        val corpus = HandoffEvaluationFixtures.loadCorpus()
        val items = corpus.cases.map { HandoffEvaluationFixtures.annotationFor(it) }
        val session = SessionDto(
            sessionId = "handoff-boundary-eval",
            packageName = "io.github.beyondwin.fixthis.sample",
            projectRoot = "/repo",
            createdAtEpochMillis = 1L,
            updatedAtEpochMillis = 1L,
            screens = corpus.cases.map { HandoffEvaluationFixtures.screenFor(it) },
            items = items.mapIndexed { index, item -> item.copy(sequenceNumber = index + 1) },
        )

        val compact = FeedbackQueueFormatter.toMarkdown(session, DetailMode.COMPACT)
        val precise = FeedbackQueueFormatter.toMarkdown(session, DetailMode.PRECISE)

        corpus.cases.filter { it.expectedBoundaryToken != null }.forEach { case ->
            val expectedToken = requireNotNull(case.expectedBoundaryToken)
            assertTrue(
                compact.contains("targetBoundary=$expectedToken"),
                "COMPACT missing boundary token for ${case.id}\n$compact",
            )
            assertTrue(
                precise.contains("- Boundary:"),
                "PRECISE missing boundary guidance for ${case.id}\n$precise",
            )
        }
    }

    @Test
    fun corpusInteropHostCaseRendersBoundaryContext() {
        val case = HandoffEvaluationFixtures.loadCorpus().cases.single { it.id == "interop-risk-with-compose-host" }
        val item = HandoffEvaluationFixtures.annotationFor(case)
        val session = SessionDto(
            sessionId = "handoff-boundary-context-eval",
            packageName = "io.github.beyondwin.fixthis.sample",
            projectRoot = "/repo",
            createdAtEpochMillis = 1L,
            updatedAtEpochMillis = 1L,
            screens = listOf(HandoffEvaluationFixtures.screenFor(case)),
            items = listOf(item.copy(sequenceNumber = 1)),
        )

        val compact = FeedbackQueueFormatter.toMarkdown(session, DetailMode.COMPACT)
        val precise = FeedbackQueueFormatter.toMarkdown(session, DetailMode.PRECISE)

        assertTrue(compact.contains("boundaryHost: tag=\"comp:NativeChartHost:chart\""), compact)
        assertTrue(
            precise.contains("- Boundary host: tag=\"comp:NativeChartHost:chart\""),
            precise,
        )
    }

    @Test
    fun corpusV2DefinesCorrectnessDimensionsForEveryCase() {
        val corpus = HandoffEvaluationFixtures.loadCorpus()

        assertEquals(2, corpus.schemaVersion)
        corpus.cases.forEach { case ->
            assertTrue(case.correctness.ownerContains.isNotBlank(), "${case.id} owner expectation missing")
            assertEquals(case.expectedRole, case.correctness.expectedRole, "${case.id} role expectation must match existing gate")
            assertTrue(case.correctness.maxConfidence.isNotBlank(), "${case.id} max confidence missing")
            assertTrue(case.correctness.promptUsabilityRequired, "${case.id} must require prompt usability")
        }
    }

    @Test
    fun corpusV2HardFailuresCatchTrustBreakingRegressions() {
        val failures = HandoffEvaluationFixtures.loadCorpus().cases.flatMap { case ->
            HandoffEvaluationFixtures.evaluateCorrectness(case).hardFailures
        }

        assertTrue(failures.isEmpty(), failures.joinToString(separator = "\n") { it.message })
    }

    @Test
    fun corpusV2CoversRequiredRiskCategories() {
        val categories = HandoffEvaluationFixtures.loadCorpus().cases.map { it.correctness.category }.toSet()

        assertTrue("shared-component" in categories)
        assertTrue("interop-risk" in categories)
        assertTrue("visual-area" in categories)
        assertTrue("weak-or-ambiguous-source" in categories)
        assertTrue("lazy-list-owner" in categories)
        assertTrue("navigation-destination-owner" in categories)
    }

    @Test
    fun compactPromptUsabilityIncludesProtocolSessionAndItemIds() {
        val corpus = HandoffEvaluationFixtures.loadCorpus()
        val items = corpus.cases.map { HandoffEvaluationFixtures.annotationFor(it) }
        val session = SessionDto(
            sessionId = "handoff-v2",
            packageName = "io.github.beyondwin.fixthis.sample",
            projectRoot = "/repo",
            createdAtEpochMillis = 1L,
            updatedAtEpochMillis = 1L,
            screens = corpus.cases.map { HandoffEvaluationFixtures.screenFor(it) },
            items = items.mapIndexed { index, item -> item.copy(sequenceNumber = index + 1) },
        )

        val markdown = CompactHandoffRenderer.render(session)

        assertTrue(markdown.contains("session_id: handoff-v2"), markdown)
        assertTrue(markdown.contains("agent_protocol:"), markdown)
        corpus.cases.forEach { case ->
            assertTrue(markdown.contains("id: item-${case.id}"), "Missing item id for ${case.id}")
        }
    }

    @Test
    fun correctnessReportSeparatesScoreFromHardFailures() {
        val case = HandoffEvaluationFixtures.loadCorpus().cases.single { it.id == "ambiguous-repeated-text" }
        val result = HandoffEvaluationFixtures.evaluateCorrectness(case)

        assertTrue(result.score in 0..100)
        assertTrue(result.dimensions.any { it.name == "confidence" })
        assertFalse(result.hardFailures.any { it.id == "overconfident-evidence" })
    }

    @Test
    fun promotionCasesReachExpectedConfidence() {
        val corpus = HandoffEvaluationFixtures.loadCorpus()
        val expected = mapOf(
            "strong-copy-high" to SelectionConfidence.HIGH,
            "single-owner-component-high" to SelectionConfidence.HIGH,
            "confident-layout-medium" to SelectionConfidence.MEDIUM,
        )
        val failures = expected.mapNotNull { (id, wanted) ->
            val case = corpus.cases.singleOrNull { it.id == id }
                ?: return@mapNotNull "$id: case not found in corpus"
            val top = HandoffEvaluationFixtures.annotationFor(case).editSurfaceCandidates.firstOrNull()
                ?: return@mapNotNull "$id: produced no edit-surface candidate"
            if (top.confidence != wanted) "$id: expected $wanted, got ${top.confidence}" else null
        }
        assertTrue(failures.isEmpty(), failures.joinToString(separator = "\n"))
    }

    private fun EditSurfaceRoleDto.renderToken(): String = name.lowercase().replace("_", "-")
}
