package io.github.beyondwin.fixthis.sample.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import io.github.beyondwin.fixthis.sample.FixThisColors
import io.github.beyondwin.fixthis.sample.model.FixThisDemoData
import io.github.beyondwin.fixthis.sample.model.ProjectMetric
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

@Composable
fun MetricCard(metric: ProjectMetric, modifier: Modifier = Modifier) {
    val featured = metric == FixThisDemoData.metrics.first()
    val theme = MaterialTheme.typography
    val sub = MaterialTheme.colorScheme.onSurfaceVariant
    val wash = FixThisColors.AccentSoft
    val surface = if (featured) {
        modifier.fillMaxWidth().heightIn(min = 156.dp).clip(RoundedCornerShape(16.dp))
            .background(wash).contours(wash).padding(20.dp)
    } else {
        modifier
    }
    Column(surface, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(metric.label, minLines = if (featured) 1 else 2, style = theme.labelLarge, color = if (featured) MaterialTheme.colorScheme.onSurface else sub)
        Text(metric.value, style = if (featured) theme.displayLarge else theme.headlineMedium)
        Text(
            metric.trendLabel,
            color = if (featured) FixThisColors.Accent else sub,
            style = if (featured) theme.labelLarge else theme.bodySmall,
        )
    }
}

// Cache the 41 closed paths until size, density or palette changes.
@Suppress("MagicNumber")
private fun Modifier.contours(wash: Color) = drawWithCache {
    val paths = (0..40).map { j ->
        val z = j / 40.0
        Path().apply {
            moveTo(0f, size.height)
            for (x in 0..340 step 4) {
                val y = 118 + 54 * exp(-(x / 110.0).pow(4)) -
                    96 * exp(-((x - 205 - 64 * z).pow(2) / 2000 + (z - 0.18).pow(2) / 0.54)) -
                    75 * exp(-((x - 310 + 28 * z).pow(2) / 1600 + (z - 0.73).pow(2) / 0.23)) +
                    21 * z + 13 * sin(x / 35.0 + 5 * z)
                lineTo(x * size.width / 340, y.toFloat() * size.height / 160)
            }
            lineTo(size.width, size.height)
            close()
        }
    }
    val line = Stroke(0.95.dp.toPx())
    val left = (132.dp.toPx() * fontScale - size.width * 0.4f).coerceAtLeast(0f)
    onDrawBehind {
        translate(left = left) {
            paths.forEach {
                drawPath(it, wash)
                drawPath(it, FixThisColors.Point, style = line)
            }
        }
    }
}
