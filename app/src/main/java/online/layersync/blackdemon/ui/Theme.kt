package online.layersync.blackdemon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Палитра v0.7: чёрное стекло + один огненный акцент (ember). */
object BD {
    val bg = Color(0xFF050505)
    val glowWarm = Color(0xFF2A0905)      // жар в центре фона
    val glowMid = Color(0xFF0B0606)
    val ember = Color(0xFFFF3B1E)         // главный акцент
    val emberHot = Color(0xFFFF7A4D)      // блик на кнопке
    val emberDeep = Color(0xFF9E1A0A)
    val emberSoft = Color(0xFFFFB39F)     // текст на огненном фоне
    val text = Color(0xFFF4F1EE)
    val soft = Color(0xFFB9B1AB)
    val muted = Color(0xFFA69D96)
    val good = Color(0xFF7EE08A)
    val gold = Color(0xFFE9C46A)
    val glass = Color.White.copy(alpha = 0.06f)
    val glassStroke = Color.White.copy(alpha = 0.12f)
    val divider = Color.White.copy(alpha = 0.08f)
}

/** «Жидкое стекло»: полупрозрачная заливка + тонкая светлая обводка. */
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(22.dp),
    fill: Color = BD.glass,
    stroke: Color = BD.glassStroke,
): Modifier = this.clip(shape).background(fill).border(1.dp, stroke, shape)

@Composable
fun BlackDemonTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = BD.ember, background = BD.bg, surface = BD.bg,
        onSurface = BD.text, onBackground = BD.text,
    ),
    content = content,
)
