package online.blackdemon.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/*
 * Liquid Glass для BlackDemon.
 * Поверхности — «жидкое стекло»: светлая полупрозрачная заливка, блик сверху и тонкая светящаяся кромка,
 * под ними — тёмный фон с медленно плывущими цветными пятнами (золото и багрянец), на которых стекло «играет».
 */

private val GlassFill = Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF), Color(0x0FFFFFFF)))
private val GlassFillStrong = Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x1FFFFFFF), Color(0x14FFFFFF)))
private val GlassEdge = Brush.linearGradient(
    listOf(Color(0x8CFFFFFF), Color(0x1AFFFFFF), Color(0x0DFFFFFF), Color(0x4DFFFFFF)),
    start = Offset.Zero, end = Offset.Infinite,
)

/** Стеклянная поверхность: заливка, блик в верхней части и светлая кромка. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(24.dp), strong: Boolean = false): Modifier =
    this.clip(shape)
        .background(if (strong) GlassFillStrong else GlassFill, shape)
        .drawWithContent {
            drawContent()
            // мягкий блик — как свет на изогнутом стекле
            drawRect(Brush.verticalGradient(listOf(Color(0x1FFFFFFF), Color.Transparent), endY = size.height * 0.45f))
        }
        .border(1.dp, GlassEdge, shape)

/** Фон: глубокий чёрный и мягкие пятна света (статичные — не тратят батарею). */
@Composable
fun GlassBackground(content: @Composable () -> Unit) {
    val a = 0.15f
    Box(Modifier.fillMaxSize().background(Color(0xFF060607))) {
        Canvas(Modifier.fillMaxSize()) {
            fun blob(cx: Float, cy: Float, r: Float, c: Color) = drawCircle(
                Brush.radialGradient(listOf(c, c.copy(alpha = c.alpha * 0.35f), Color.Transparent), center = Offset(cx, cy), radius = r),
                radius = r, center = Offset(cx, cy),
            )
            val w = size.width; val h = size.height
            val k = (a * 2 * Math.PI).toFloat()
            blob(w * (0.20f + 0.08f * sin(k)), h * (0.18f + 0.04f * cos(k)), w * 0.75f, Color(0x59FFB21A))
            blob(w * (0.90f - 0.06f * cos(k)), h * (0.42f + 0.05f * sin(k)), w * 0.70f, Color(0x4DC8102E))
            blob(w * (0.35f + 0.07f * cos(k)), h * (0.88f - 0.03f * sin(k)), w * 0.80f, Color(0x40FF7A00))
        }
        content()
    }
}

/** Шестиугольник. */
val HexShape = androidx.compose.foundation.shape.GenericShape { size, _ ->
    val r = minOf(size.width, size.height) / 2
    val cx = size.width / 2; val cy = size.height / 2
    for (i in 0..5) {
        val ang = Math.toRadians((60 * i - 90).toDouble())
        val x = cx + r * cos(ang).toFloat(); val y = cy + r * sin(ang).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** Мини-график скорости. */
@Composable
fun Sparkline(values: List<Long>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val max = (values.maxOrNull() ?: 1L).coerceAtLeast(1L).toFloat()
        val step = size.width / (values.size - 1)
        val line = Path()
        values.forEachIndexed { i, v ->
            val x = i * step; val y = size.height - (v / max) * size.height * 0.9f
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        val fill = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), Color.Transparent)))
        drawPath(line, color, style = Stroke(2.dp.toPx()))
    }
}
