package online.layersync.blackdemon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import online.layersync.blackdemon.R

/** BlackDemon: обсидиановое стекло и раскалённый crimson-акцент. */
object BD {
    val bg = Color(0xFF060305)
    val glowCool = Color(0xFF1B0710)
    val glowWarm = Color(0xFF4A0B12)
    val glowMid = Color(0xFF0D0508)
    val ember = Color(0xFFE5173F)
    val emberHot = Color(0xFFFF5A5F)
    val emberDeep = Color(0xFF7A0A20)
    val emberSoft = Color(0xFFFFB3BC)
    val text = Color(0xFFFFF7F4)
    val soft = Color(0xFFD8C8CA)
    val muted = Color(0xFF937E82)
    val good = Color(0xFF4ADE80)
    val gold = Color(0xFFF4C25A)
    val glass = Color.White.copy(alpha = 0.06f)
    val glassStroke = Color.White.copy(alpha = 0.18f)
    val divider = Color.White.copy(alpha = 0.09f)
    val card = Color(0xFF12080C)
}

/** Один шрифт на всё приложение: Manrope, кириллица и латиница. */
val BrandFont = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_black, FontWeight.ExtraBold),
    Font(R.font.manrope_black, FontWeight.Black),
)

/** Liquid glass: полупрозрачный градиент и светлая кромка. */
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(24.dp),
    fill: Color = BD.glass,
    stroke: Color = Color.White,
): Modifier {
    val rim = if (stroke == Color.White) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.40f),
            0.45f to Color.White.copy(alpha = 0.07f),
            1f to BD.ember.copy(alpha = 0.18f),
        )
    } else {
        Brush.verticalGradient(listOf(stroke.copy(alpha = 0.95f), stroke.copy(alpha = 0.24f)))
    }
    return this.clip(shape)
        .background(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.13f),
                0.22f to fill,
                1f to BD.emberDeep.copy(alpha = 0.10f),
            )
        )
        .border(1.dp, rim, shape)
}

/** Плотная обсидиановая карточка с тонкой ember-кромкой. */
fun Modifier.tile(shape: Shape = RoundedCornerShape(22.dp)): Modifier =
    this.clip(shape).background(BD.card).border(1.dp, BD.ember.copy(alpha = 0.14f), shape)

@Composable
fun BlackDemonTheme(content: @Composable () -> Unit) {
    val base = TextStyle(fontFamily = BrandFont, color = BD.text)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = BD.ember, background = BD.bg, surface = BD.bg,
            onSurface = BD.text, onBackground = BD.text,
        ),
        typography = Typography(
            bodyLarge = base.copy(fontSize = 15.sp),
            bodyMedium = base.copy(fontSize = 13.sp),
            titleLarge = base.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
            labelLarge = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
        ),
    ) {
        CompositionLocalProvider(LocalTextStyle provides base, content = content)
    }
}
