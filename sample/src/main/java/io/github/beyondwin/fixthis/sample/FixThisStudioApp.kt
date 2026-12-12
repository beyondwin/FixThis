package io.github.beyondwin.fixthis.sample

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.beyondwin.fixthis.sample.screens.DiagnosticsScreen
import io.github.beyondwin.fixthis.sample.screens.HomeScreen
import io.github.beyondwin.fixthis.sample.screens.ProjectScreen
import io.github.beyondwin.fixthis.sample.screens.QueueScreen
import io.github.beyondwin.fixthis.sample.screens.ReviewScreen

enum class FixThisTab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Outlined.Home),
    Queue("Queue", Icons.AutoMirrored.Outlined.Assignment),
    Project("Project", Icons.Outlined.Work),
    Review("Review", Icons.Outlined.RateReview),
    Diagnostics("Diagnostics", Icons.Outlined.Build),
}

@Composable
fun FixThisStudioApp() {
    FixThisTheme {
        var selectedTabName by rememberSaveable { mutableStateOf(FixThisTab.Home.name) }
        val selected = FixThisTab.entries.firstOrNull { it.name == selectedTabName } ?: FixThisTab.Home

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = { TabBar(selected) { selectedTabName = it.name } },
        ) { padding ->
            // Only the sample reserves space for the independent debug window.
            val indicator = with(LocalDensity.current) { 20.sp.toDp() } + 20.dp
            Box(Modifier.padding(top = indicator)) { FixThisTabContent(selected, padding) }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun TabBar(selected: FixThisTab, select: (FixThisTab) -> Unit) {
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    Column(Modifier.navigationBarsPadding()) {
        HorizontalDivider()
        BoxWithConstraints {
            val tabs = FixThisTab.entries
            val width = maxOf(maxWidth / tabs.size, 71.dp * density.fontScale).coerceAtMost(maxWidth)
            LaunchedEffect(selected, width, maxWidth) {
                val end = with(density) { (width * (selected.ordinal + 1)).roundToPx() }
                val viewport = with(density) { maxWidth.roundToPx() }
                scroll.scrollTo(scroll.value.coerceIn((end - viewport).coerceAtLeast(0), end - with(density) { width.roundToPx() }))
            }
            Row(Modifier.horizontalScroll(scroll).selectableGroup()) {
                tabs.forEach { tab ->
                    val active = selected == tab
                    val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        Modifier.width(width).heightIn(min = 48.dp)
                            .selectable(active, role = Role.Tab) { select(tab) }
                            .semantics { contentDescription = "${tab.label} tab" }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(tab.icon, null, Modifier.size(22.dp), tint = color)
                        Text(tab.label, color = color, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
private fun FixThisTabContent(tab: FixThisTab, padding: PaddingValues) {
    when (tab) {
        FixThisTab.Home -> HomeScreen(padding)
        FixThisTab.Queue -> QueueScreen(padding)
        FixThisTab.Project -> ProjectScreen(padding)
        FixThisTab.Review -> ReviewScreen(padding)
        FixThisTab.Diagnostics -> DiagnosticsScreen(padding)
    }
}
