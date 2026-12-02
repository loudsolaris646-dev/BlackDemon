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
    // Золотой неон (основной акцент). Имя Red оставлено для совместимости с экранами.
    val Red = Color(0xFFFFC21A)
    val Neon = Color(0xFFFFD43B)
    val Gold = Color(0xFFFFC21A)
    val GoldDeep = Color(0xFFE08A00)
    val Danger = Color(0xFFFF453A)
    val OnGold = Color(0xFF130E00)
    val Orange = Color(0xFFFF9F0A)
    val Green = Color(0xFF22D37A)
    val Yellow = Color(0xFFFFC542)
    val Text2 = Color(0xFF8C8C9A)
    val Glow = Brush.linearGradient(listOf(Color(0xFFFFE066), Color(0xFFFFC21A), Color(0xFFFF9F0A)))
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
            onPrimary = BDColors.OnGold,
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
