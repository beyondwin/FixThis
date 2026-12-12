@file:Suppress("MagicNumber") // Point palette and type scale.

package io.github.beyondwin.fixthis.sample

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object FixThisColors {
    val Point = Color(0xffff5227)
    val Accent @Composable get() = MaterialTheme.colorScheme.primary
    val AccentSoft @Composable get() = MaterialTheme.colorScheme.primaryContainer
    val Critical @Composable get() = MaterialTheme.colorScheme.error
    val CriticalSoft @Composable get() = MaterialTheme.colorScheme.errorContainer
    val Neutral @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val NeutralSoft @Composable get() = MaterialTheme.colorScheme.surfaceVariant
    val Warning @Composable get() = MaterialTheme.colorScheme.tertiary
    val WarningSoft @Composable get() = MaterialTheme.colorScheme.tertiaryContainer
    val Success @Composable get() = MaterialTheme.colorScheme.secondary
    val SuccessSoft @Composable get() = MaterialTheme.colorScheme.secondaryContainer
}

private val light = lightColorScheme(
    primary = Color(0xffbb370d), primaryContainer = Color(0xfffff1e6),
    secondary = Color(0xff147657), secondaryContainer = Color(0xffe3f5eb),
    tertiary = Color(0xff905200), tertiaryContainer = Color(0xfffff2d5),
    background = Color.White, onBackground = Color(0xff1d1f22),
    surface = Color.White, onSurface = Color(0xff1d1f22),
    surfaceContainer = Color(0xfff6f7f8), surfaceContainerHigh = Color.White,
    surfaceVariant = Color(0xffedf0f2), onSurfaceVariant = Color(0xff60656e),
    outline = Color(0xff60656e), outlineVariant = Color(0xffe4e6e9),
    error = Color(0xffac2b36), errorContainer = Color(0xffffedef),
)

private val dark = darkColorScheme(
    primary = Color(0xffff906d), onPrimary = Color(0xff1d1f22), primaryContainer = Color(0xff3b251f),
    secondary = Color(0xff74dbb1), secondaryContainer = Color(0xff183a2e),
    tertiary = Color(0xffffd288), tertiaryContainer = Color(0xff402f19),
    background = Color(0xff1d1f22), onBackground = Color(0xfff7f7f8),
    surface = Color(0xff1d1f22), onSurface = Color(0xfff7f7f8),
    surfaceContainer = Color(0xff232529), surfaceContainerHigh = Color(0xff232529),
    surfaceVariant = Color(0xff31343a), onSurfaceVariant = Color(0xffb8bdc6),
    outline = Color(0xffb8bdc6), outlineVariant = Color(0xff34373a),
    error = Color(0xffff9898), errorContainer = Color(0xff48252a),
)

private val sans = FontFamily(
    Font(R.font.dm_sans_500, FontWeight.Medium),
    Font(R.font.dm_sans_600, FontWeight.SemiBold),
    Font(R.font.dm_sans_700, FontWeight.Bold),
)
val codeFont = FontFamily(Font(R.font.plex_mono_500, FontWeight.Medium))

private fun type(size: Int, height: Int, weight: FontWeight = FontWeight.Bold, tracking: Double = -0.035) = TextStyle(
    fontFamily = sans,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = height.sp,
    letterSpacing = (size * tracking).sp,
)

private val FixThisTypography = Typography(
    displayLarge = type(64, 70, tracking = -0.04),
    headlineMedium = type(29, 34),
    headlineSmall = type(21, 25),
    titleLarge = type(19, 23),
    titleMedium = type(17, 21),
    titleSmall = type(15, 20, FontWeight.SemiBold, -0.012),
    bodyLarge = type(15, 22, FontWeight.Medium, 0.0),
    bodyMedium = type(15, 22, FontWeight.Medium, 0.0),
    bodySmall = type(12, 17, FontWeight.Medium, 0.0),
    labelLarge = type(13, 19, FontWeight.SemiBold, -0.012),
    labelMedium = type(12, 17, FontWeight.SemiBold, -0.012),
    labelSmall = type(12, 17, FontWeight.Medium, 0.0),
)

@Composable
internal fun screenInsets(): PaddingValues {
    val side = if (LocalConfiguration.current.screenWidthDp <= 360) 16.dp else 22.dp
    return PaddingValues(side, 14.dp, side, 32.dp)
}

@Composable
fun FixThisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) dark else light,
        typography = FixThisTypography,
        shapes = Shapes(
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(16.dp),
            extraLarge = RoundedCornerShape(18.dp),
        ),
        content = content,
    )
}
