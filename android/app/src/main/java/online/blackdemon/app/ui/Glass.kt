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

private val GlassFill = Brush.verticalGradient(listOf(Color(0x24FFF1D6), Color(0x10FFE0A0), Color(0x0AFFC864)))
private val GlassFillStrong = Brush.verticalGradient(listOf(Color(0x33FFF1D6), Color(0x1AFFE0A0), Color(0x12FFC864)))
private val GlassEdge = Brush.linearGradient(
    listOf(Color(0x8CFFFFFF), Color(0x1FFFFFFF), Color(0x0AFFFFFF), Color(0x4DFFD54A)),
    start = Offset.Zero, end = Offset.Infinite,
)

/** Стеклянная поверхность: заливка, блик в верхней части и светлая кромка. */
/**
 * Liquid Glass: полупрозрачная «капля» стекла.
 *  • заливка — тёплое матовое стекло, сверху светлее;
 *  • блик — светлая полоса по верхней трети и яркая кромка слева-сверху;
 *  • снизу — мягкое янтарное преломление, как свет, прошедший через стекло.
 */
fun Modifier.glass(shape: Shape = RoundedCornerShape(26.dp), strong: Boolean = false): Modifier =
    this.clip(shape)
        .background(if (strong) GlassFillStrong else GlassFill, shape)
        .drawWithContent {
            // преломление снизу
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x1FFFB300)), startY = size.height * 0.55f))
            drawContent()
            // блик на изогнутом стекле
            drawRect(Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x08FFFFFF), Color.Transparent), endY = size.height * 0.42f))
            drawRect(Brush.radialGradient(listOf(Color(0x24FFFFFF), Color.Transparent),
                center = Offset(size.width * 0.18f, 0f), radius = size.width * 0.45f))
        }
        .border(1.dp, GlassEdge, shape)

/** Янтарная «жидкая» капсула: активная вкладка, главные кнопки. */
fun Modifier.liquidPill(shape: Shape = RoundedCornerShape(50)): Modifier =
    this.clip(shape)
        .background(Brush.verticalGradient(listOf(Color(0xFFFFE27A), Color(0xFFFFB300), Color(0xFFF09000))), shape)
        .drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(listOf(Color(0x80FFFFFF), Color.Transparent), endY = size.height * 0.5f))
        }
        .border(1.dp, Brush.verticalGradient(listOf(Color(0xCCFFF6D6), Color(0x33FF8A00))), shape)

/** Фон v0.7: глубокий чёрный и «жар» за кнопкой — красное свечение по центру и слабые угли по краям (статично). */
@Composable
fun GlassBackground(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xFF070604))) {
        Canvas(Modifier.fillMaxSize()) {
            fun blob(cx: Float, cy: Float, r: Float, c: Color) = drawCircle(
                Brush.radialGradient(listOf(c, c.copy(alpha = c.alpha * 0.35f), Color.Transparent), center = Offset(cx, cy), radius = r),
                radius = r, center = Offset(cx, cy),
            )
            val w = size.width; val h = size.height
            blob(w * 0.50f, h * 0.44f, w * 0.95f, Color(0x80553300))   // янтарный жар за щитом
            blob(w * 0.05f, h * 0.05f, w * 0.60f, Color(0x26FFB300))
            blob(w * 0.95f, h * 0.95f, w * 0.70f, Color(0x1FFF8A00))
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

/** Сота-плашка: прямоугольник со скошенными боковыми углами (как у шестигранника). */
class HexCardShape(private val cut: androidx.compose.ui.unit.Dp = 12.dp) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val c = with(density) { cut.toPx() }.coerceAtMost(size.height / 2)
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(c, 0f); lineTo(size.width - c, 0f); lineTo(size.width, size.height / 2)
            lineTo(size.width - c, size.height); lineTo(c, size.height); lineTo(0f, size.height / 2); close()
        }
        return androidx.compose.ui.graphics.Outline.Generic(path)
    }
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
