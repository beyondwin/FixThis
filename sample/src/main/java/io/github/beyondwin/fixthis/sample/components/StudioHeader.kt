@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.beyondwin.fixthis.sample.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.beyondwin.fixthis.sample.FixThisColors
import io.github.beyondwin.fixthis.sample.model.FixThisDemoData

@Composable
fun StudioHeader(
    title: String,
    subtitle: String,
    status: String,
    modifier: Modifier = Modifier,
) {
    val home = title == FixThisDemoData.productName
    val live = status == "Live"
    Column(modifier.testTag("comp:StudioHeader:root").fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (home) PointMark()
                Text(title, style = if (home) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium)
            }
            StatusChip(
                status,
                if (live) FixThisColors.SuccessSoft else FixThisColors.AccentSoft,
                if (live) FixThisColors.Success else FixThisColors.Accent,
            )
        }
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Suppress("MagicNumber", "FunctionNaming")
@Composable
private fun PointMark() {
    Canvas(Modifier.size(26.dp)) {
        scale(size.width / 36f, pivot = Offset.Zero) {
            drawPath(
                Path().apply {
                    moveTo(3f, 3f)
                    lineTo(34f, 3f)
                    lineTo(27f, 10f)
                    lineTo(10f, 10f)
                    lineTo(10f, 27f)
                    lineTo(3f, 34f)
                    close()
                    moveTo(14f, 14f)
                    lineTo(30f, 14f)
                    lineTo(23f, 21f)
                    lineTo(21f, 21f)
                    lineTo(21f, 23f)
                    lineTo(14f, 30f)
                    close()
                },
                FixThisColors.Point,
            )
        }
    }
}
