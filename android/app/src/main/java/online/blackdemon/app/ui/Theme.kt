package online.blackdemon.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object BDColors {
    val Bg = Color(0xFF09090C)
    // стекло: полупрозрачные поверхности (Liquid Glass)
    val Card = Color(0x17FFFFFF)
    val CardHi = Color(0x29FFFFFF)
    val Sheet = Color(0xF2141419)   // нижние листы и диалоги — почти непрозрачные
    val Red = Color(0xFFE5193C)
    val Neon = Color(0xFFFF2A4D)
    val Orange = Color(0xFFFF5A36)
    val Green = Color(0xFF22D37A)
    val Yellow = Color(0xFFFFC542)
    val Text2 = Color(0xFF8C8C9A)
    val Glow = Brush.linearGradient(listOf(Red, Orange))
}

fun pingColor(ms: Int?): Color = when {
    ms == null -> BDColors.Text2
    ms < 150 -> BDColors.Green
    ms < 350 -> BDColors.Yellow
    else -> BDColors.Orange
}

@Composable
fun BlackDemonTheme(content: @Composable () -> Unit) {
    // приложение всегда в тёмной теме
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = BDColors.Red,
            onPrimary = Color.White,
            secondary = BDColors.Orange,
            background = BDColors.Bg,
            surface = BDColors.Bg,
            surfaceContainer = BDColors.Sheet,
            surfaceContainerHigh = BDColors.Sheet,
            surfaceContainerLow = BDColors.Sheet,
            onSurface = Color.White,
            onSurfaceVariant = BDColors.Text2,
        ),
        content = content,
    )
}
