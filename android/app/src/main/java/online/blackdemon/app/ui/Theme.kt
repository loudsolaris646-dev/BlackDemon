package online.blackdemon.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object BDColors {
    val Bg = Color(0xFF0A0A0A)        // Void
    // стекло: нейтральное, с лёгким фиолетовым отливом ночи
    val Card = Color(0xFF141416)       // карточки 2.0: плоский почти-чёрный
    val CardHi = Color(0xFF1C1C1F)
    val Sheet = Color(0xFF0F0F11)
    // Брендбук BlackDemon: Void + Ember Red #E11D2E + Flame #FF6A2B (только свечения). Имена Red/Gold/Neon сохранены для экранов.
    val Red = Color(0xFFE11D2E)       // корона — главный акцент
    val Neon = Color(0xFFFF6A2B)
    val Gold = Color(0xFFFF6A2B)      // светлый акцент для текста
    val GoldDeep = Color(0xFFB3141F)
    val EmberSoft = Color(0xFFFF6A2B)
    val Violet = Color(0xFF3B0A10)
    val Eye = Color(0xFFE11D2E)
    val Danger = Color(0xFFFF453A)
    val OnGold = Color(0xFFFFFFFF)    // на алой заливке — белый текст
    val Orange = Color(0xFFFF8A65)
    val Green = Color(0xFF2ECC71)
    val Yellow = Color(0xFFFFC542)
    val Text2 = Color(0xFFA9A4AA)   // вторичный текст (светлее Dust из брендбука — читаемость на солнце)
    val Glow = Brush.verticalGradient(listOf(Color(0xFFFF6A2B), Color(0xFFE11D2E)))
    val Stripe1 = Color(0xFFFF6A2B)
    val Stripe2 = Color(0xFF2A0612)
    val Line = Color(0x1FFFFFFF)       // тонкая кромка карточек
    val Chip = Color(0xFF1C1C1F)       // круглые кнопки-иконки, флаги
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

/** Unbounded — фирменный шрифт заголовков и логотипа BlackDemon (OFL). */
val Unbounded = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(online.blackdemon.app.R.font.unbounded_semibold, androidx.compose.ui.text.font.FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(online.blackdemon.app.R.font.unbounded_bold, androidx.compose.ui.text.font.FontWeight.Bold),
    androidx.compose.ui.text.font.Font(online.blackdemon.app.R.font.unbounded_bold, androidx.compose.ui.text.font.FontWeight.ExtraBold),
    androidx.compose.ui.text.font.Font(online.blackdemon.app.R.font.unbounded_bold, androidx.compose.ui.text.font.FontWeight.Black),
)

private fun interTypography(): androidx.compose.material3.Typography {
    val t = androidx.compose.material3.Typography()
    fun f(s: androidx.compose.ui.text.TextStyle) = s.copy(fontFamily = Inter)
    fun u(s: androidx.compose.ui.text.TextStyle) = s.copy(fontFamily = Unbounded)
    return t.copy(
        displayLarge = u(t.displayLarge), displayMedium = u(t.displayMedium), displaySmall = u(t.displaySmall),
        headlineLarge = u(t.headlineLarge), headlineMedium = u(t.headlineMedium), headlineSmall = u(t.headlineSmall),
        titleLarge = u(t.titleLarge), titleMedium = f(t.titleMedium), titleSmall = f(t.titleSmall),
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
        // компактный шрифт во всём приложении (−15%), с учётом системного масштаба пользователя
        val d = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale * 0.85f),
            content = content,
        )
    }
}
