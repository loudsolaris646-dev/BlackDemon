package online.layersync.blackdemon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Чёрное стекло BlackDemon: холодный блик сверху, один огненный акцент. */
object BD {
    val bg = Color(0xFF07060A)
    val glowCool = Color(0xFF243044)
    val glowWarm = Color(0xFF3A120C)
    val glowMid = Color(0xFF100C10)
    val ember = Color(0xFFFF3B1E)
    val emberHot = Color(0xFFFF7A4D)
    val emberDeep = Color(0xFF9E1A0A)
    val emberSoft = Color(0xFFFFB39F)
    val text = Color(0xFFF6F4F1)
    val soft = Color(0xFFC4BDB6)
    val muted = Color(0xFF9C948C)
    val good = Color(0xFF7EE08A)
    val gold = Color(0xFFE9C46A)
    val glass = Color.White.copy(alpha = 0.07f)
    val glassStroke = Color.White.copy(alpha = 0.22f)
    val divider = Color.White.copy(alpha = 0.10f)
}

/** Liquid glass: полупрозрачный градиент и светлая кромка, как у мокрого стекла. */
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(24.dp),
    fill: Color = BD.glass,
    stroke: Color = Color.White,
): Modifier {
    val rim = if (stroke == Color.White) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.62f),
            0.45f to Color.White.copy(alpha = 0.10f),
            1f to Color.White.copy(alpha = 0.32f),
        )
    } else {
        Brush.verticalGradient(listOf(stroke.copy(alpha = 0.95f), stroke.copy(alpha = 0.28f)))
    }
    return this.clip(shape)
        .background(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.20f),
                0.22f to fill,
                1f to Color.White.copy(alpha = 0.035f),
            )
        )
        .border(1.dp, rim, shape)
}

@Composable
fun BlackDemonTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = BD.ember, background = BD.bg, surface = BD.bg,
        onSurface = BD.text, onBackground = BD.text,
    ),
    content = content,
)
