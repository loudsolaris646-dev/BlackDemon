package online.blackdemon.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object BDColors {
    val Bg = Color(0xFF070604)
    // стекло: полупрозрачные поверхности с тёплым янтарным оттенком
    val Card = Color(0x17FFE6B0)
    val CardHi = Color(0x29FFE6B0)
    val Sheet = Color(0xF2140F06)
    // BlackDemon Hornet: чёрный + янтарь шершня. Имена Red/Gold/Neon сохранены для экранов — теперь это янтарь.
    val Red = Color(0xFFFFB300)       // главный акцент (янтарь)
    val Neon = Color(0xFFFFC21A)
    val Gold = Color(0xFFFFD54A)
    val GoldDeep = Color(0xFFE08600)
    val EmberSoft = Color(0xFFFFE08A) // текст-акцент на тёмном
    val Eye = Color(0xFFFF2A1A)       // глаза демона — красный только для «жала» и опасности
    val Danger = Color(0xFFFF453A)
    val OnGold = Color(0xFF140D02)    // текст на янтарной заливке — тёмный
    val Orange = Color(0xFFFF8A00)
    val Green = Color(0xFF9BE15D)
    val Yellow = Color(0xFFFFD54A)
    val Text2 = Color(0xFFB8AD98)
    val Glow = Brush.linearGradient(listOf(Color(0xFFFFE27A), Color(0xFFFFB300), Color(0xFFFF8A00)))
    /** Осиные полосы: янтарь/чёрный по диагонали. */
    val Stripe1 = Color(0xFFFFC21A)
    val Stripe2 = Color(0xFF140D02)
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
