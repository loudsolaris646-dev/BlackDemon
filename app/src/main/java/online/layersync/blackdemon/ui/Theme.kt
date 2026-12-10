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

/** Чёрное стекло BlackDemon: холодный блик сверху, один огненный акцент. */
object BD {
    val bg = Color(0xFF000000)
    val glowCool = Color(0xFF1A1420)
    val glowWarm = Color(0xFF3A120C)
    val glowMid = Color(0xFF100C10)
    val ember = Color(0xFFFF3B1E)
    val emberHot = Color(0xFFFF7A4D)
    val emberDeep = Color(0xFF9E1A0A)
    val emberSoft = Color(0xFFFFB39F)
    val text = Color(0xFFF6F4F1)
    val soft = Color(0xFFC4BDB6)
    val muted = Color(0xFF8E8882)
    val good = Color(0xFF3DDC84)
    val gold = Color(0xFFE9C46A)
    val glass = Color.White.copy(alpha = 0.07f)
    val glassStroke = Color.White.copy(alpha = 0.22f)
    val divider = Color.White.copy(alpha = 0.10f)
    val card = Color(0xFF141416)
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
            0f to Color.White.copy(alpha = 0.45f),
            0.45f to Color.White.copy(alpha = 0.08f),
            1f to Color.White.copy(alpha = 0.22f),
        )
    } else {
        Brush.verticalGradient(listOf(stroke.copy(alpha = 0.95f), stroke.copy(alpha = 0.28f)))
    }
    return this.clip(shape)
        .background(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.16f),
                0.22f to fill,
                1f to Color.White.copy(alpha = 0.03f),
            )
        )
        .border(1.dp, rim, shape)
}

/** Плотная тёмная карточка главного экрана. */
fun Modifier.tile(shape: Shape = RoundedCornerShape(22.dp)): Modifier =
    this.clip(shape).background(BD.card).border(1.dp, Color.White.copy(alpha = 0.08f), shape)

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
