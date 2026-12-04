package online.blackdemon.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object BDColors {
    val Bg = Color(0xFF030205)
    // стекло: нейтральное, с лёгким фиолетовым отливом ночи
    val Card = Color(0x17FFFFFF)
    val CardHi = Color(0x29FFFFFF)
    val Sheet = Color(0xF20D0610)
    // BlackDemon «Затмение»: чёрный + алая корона + фиолет ночи. Имена Red/Gold/Neon сохранены для экранов.
    val Red = Color(0xFFFF2B4A)       // корона — главный акцент
    val Neon = Color(0xFFFF5470)
    val Gold = Color(0xFFFF8FA3)      // светлый акцент для текста
    val GoldDeep = Color(0xFFD1102E)
    val EmberSoft = Color(0xFFFF8FA3)
    val Violet = Color(0xFF8C1A5A)
    val Eye = Color(0xFFFF2B4A)
    val Danger = Color(0xFFFF453A)
    val OnGold = Color(0xFFFFFFFF)    // на алой заливке — белый текст
    val Orange = Color(0xFFFF8A65)
    val Green = Color(0xFF7EE0A4)
    val Yellow = Color(0xFFFFC542)
    val Text2 = Color(0xFFA99BB3)
    val Glow = Brush.verticalGradient(listOf(Color(0xFFFF5470), Color(0xFFD1102E)))
    val Stripe1 = Color(0xFFFF5470)
    val Stripe2 = Color(0xFF2A0612)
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
    ) {
        // компактный шрифт во всём приложении (−10%), с учётом системного масштаба пользователя
        val d = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale * 0.9f),
            content = content,
        )
    }
}
