package io.github.beyondwin.fixthis.sample.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.beyondwin.fixthis.sample.FixThisColors

@Suppress("FunctionNaming")
@Composable
fun PreviewPanel(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    payment: Boolean = false,
) {
    val semanticsModifier = if (contentDescription == null) {
        Modifier
    } else {
        Modifier.semantics { this.contentDescription = contentDescription }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(semanticsModifier)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(
            subtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        if (payment) {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.small).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Total", style = MaterialTheme.typography.bodySmall)
                    Text("$84.00", style = MaterialTheme.typography.titleSmall)
                }
                Text(
                    "Pay now",
                    Modifier.weight(1f).border(1.dp, FixThisColors.Point, MaterialTheme.shapes.small).padding(12.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        } else {
            SparklineSurface(height = 96.dp)
        }
    }
}

private const val BAR_WIDTH_RATIO = 0.65f

@Suppress("FunctionNaming")
@Composable
fun SparklineSurface(
    modifier: Modifier = Modifier,
    height: Dp = 112.dp,
    bars: Boolean = false,
) {
    val primary = FixThisColors.Point
    val ink = MaterialTheme.colorScheme.onSurface
    val track = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp)).padding(12.dp),
    ) {
        val points = listOf(0.72f, 0.45f, 0.58f, 0.32f, 0.5f, 0.25f, 0.38f)
        if (bars) {
            val step = size.width / SIGNAL_BAR_COUNT
            repeat(SIGNAL_BAR_COUNT) { i ->
                val x = (i + 0.5f) * step
                drawLine(
                    if (i == HIGHLIGHT_BAR) primary else ink,
                    Offset(x, size.height),
                    Offset(x, size.height * points[i % points.size]),
                    step * BAR_WIDTH_RATIO,
                    cap = StrokeCap.Round,
                )
            }
            return@Canvas
        }
        val step = size.width / points.lastIndex.coerceAtLeast(1)
        val path = Path()
        points.forEachIndexed { index, value ->
            val point = Offset(index * step, size.height * value)
            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        drawLine(
            color = track,
            start = Offset(0f, size.height * 0.72f),
            end = Offset(size.width, size.height * 0.72f),
            strokeWidth = 1.dp.toPx(),
        )
        drawPath(
            path = path,
            color = primary,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

private const val SIGNAL_BAR_COUNT = 36
private const val HIGHLIGHT_BAR = 25
