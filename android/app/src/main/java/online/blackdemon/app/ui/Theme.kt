package online.blackdemon.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object BDColors {
    val Bg = Color(0xFF060507)
    // стекло: полупрозрачные поверхности (Liquid Glass)
    val Card = Color(0x17FFFFFF)
    val CardHi = Color(0x29FFFFFF)
    val Sheet = Color(0xF2140C0B)   // нижние листы и диалоги — почти непрозрачные, с тёплым оттенком
    // v0.7 «Ember»: огненный акцент вместо золота. Старые имена (Red, Gold, Neon) оставлены для совместимости с экранами.
    val Red = Color(0xFFFF4A2B)
    val Neon = Color(0xFFFF7A3D)
    val Gold = Color(0xFFFF8A4C)
    val GoldDeep = Color(0xFFC21A0A)
    val EmberSoft = Color(0xFFFFC4B0)
    val Danger = Color(0xFFFF453A)
    val OnGold = Color(0xFFFFFFFF)  // текст на огненной заливке
    val Orange = Color(0xFFFF9F0A)
    val Green = Color(0xFF4ADE80)
    val Yellow = Color(0xFFFFC542)
    val Text2 = Color(0xFFB5ADA8)
    val Glow = Brush.linearGradient(listOf(Color(0xFFFF2D55), Color(0xFFFF4A2B), Color(0xFFFF9500)))
}

fun pingColor(ms: Int?): Color = when {
    ms == null -> BDColors.Text2
    ms < 150 -> BDColors.Green
    ms < 350 -> BDColors.Yellow
    else -> BDColors.Orange
}

/** Inter — современный и хорошо читаемый шрифт с кириллицей (OFL). */
val Inter = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(online.blackdemon.app.R.font.inter_regular, androidx.compose.ui.text.font.FontWeight.Normal),
    androidx.compose.ui.text.font.Font(online.blackdemon.app.R.font.inter_medium, androidx.compose.ui.text.font.FontWeight.Medium),
    androidx.compose.ui.text.font.Font(online.blackdemon.app.R.font.inter_semibold, androidx.compose.ui.text.font.FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(online.blackdemon.app.R.font.inter_bold, androidx.compose.ui.text.font.FontWeight.Bold),
    androidx.compose.ui.text.font.Font(online.blackdemon.app.R.font.inter_extrabold, androidx.compose.ui.text.font.FontWeight.ExtraBold),
    androidx.compose.ui.text.font.Font(online.blackdemon.app.R.font.inter_extrabold, androidx.compose.ui.text.font.FontWeight.Black),
)

private fun interTypography(): androidx.compose.material3.Typography {
    val t = androidx.compose.material3.Typography()
    fun f(s: androidx.compose.ui.text.TextStyle) = s.copy(fontFamily = Inter)
    return t.copy(
        displayLarge = f(t.displayLarge), displayMedium = f(t.displayMedium), displaySmall = f(t.displaySmall),
        headlineLarge = f(t.headlineLarge), headlineMedium = f(t.headlineMedium), headlineSmall = f(t.headlineSmall),
        titleLarge = f(t.titleLarge), titleMedium = f(t.titleMedium), titleSmall = f(t.titleSmall),
        bodyLarge = f(t.bodyLarge), bodyMedium = f(t.bodyMedium), bodySmall = f(t.bodySmall),
        labelLarge = f(t.labelLarge), labelMedium = f(t.labelMedium), labelSmall = f(t.labelSmall),
    )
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
        typography = interTypography(),
        content = content,
    )
}
