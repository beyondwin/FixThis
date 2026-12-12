package io.github.beyondwin.fixthis.sample.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.beyondwin.fixthis.sample.components.FeedbackCard
import io.github.beyondwin.fixthis.sample.components.InfoRow
import io.github.beyondwin.fixthis.sample.components.MetricCard
import io.github.beyondwin.fixthis.sample.components.SectionHeader
import io.github.beyondwin.fixthis.sample.components.StudioHeader
import io.github.beyondwin.fixthis.sample.model.FixThisDemoData
import io.github.beyondwin.fixthis.sample.screenInsets

@Composable
fun HomeScreen(padding: PaddingValues) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = screenInsets(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            StudioHeader(
                title = "FixThis Studio",
                subtitle = "Review work, at a glance",
                status = "Live",
            )
        }
        item {
            HomePrimaryAction()
        }
        item { SummaryMetric(0) }
        item {
            if (LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale >= MIN_PAIRED_METRICS_WIDTH) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (index in 1..FixThisDemoData.metrics.lastIndex) SummaryMetric(index, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (index in 1..FixThisDemoData.metrics.lastIndex) SummaryMetric(index)
                }
            }
        }
        item { SectionHeader("Priority feedback", "Open queue") }
        items(FixThisDemoData.feedbackItems.take(2)) { item ->
            FeedbackCard(item)
        }
        item { SectionHeader("Recent activity") }
        items(FixThisDemoData.activity) { activity ->
            InfoRow(
                activity.title,
                activity.detail,
                "${activity.category} - ${activity.timeLabel}",
            )
        }
    }
}

@Composable
private fun HomePrimaryAction() {
    SectionHeader(
        title = "Project health",
        action = "Refresh",
        actionModifier = Modifier.testTag("comp:HomePrimaryAction:primary"),
    )
}

private const val SummaryMetricCardCount = 3

private const val MIN_PAIRED_METRICS_WIDTH = 350

@Suppress("FunctionNaming")
@Composable
private fun SummaryMetric(index: Int, modifier: Modifier = Modifier) {
    val tagged = if (index < SummaryMetricCardCount) modifier.testTag("comp:MetricCard:summary") else modifier
    MetricCard(FixThisDemoData.metrics[index], tagged)
}
