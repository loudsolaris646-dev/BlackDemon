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

private val GlassFill = Brush.verticalGradient(listOf(Color(0x1FFFFFFF), Color(0x0DFFFFFF), Color(0x0AC890D2)))
private val GlassFillStrong = Brush.verticalGradient(listOf(Color(0x2BFFFFFF), Color(0x14FFFFFF), Color(0x14C890D2)))
private val GlassEdge = Brush.linearGradient(
    listOf(Color(0x8CFFFFFF), Color(0x1FFFFFFF), Color(0x0AFFFFFF), Color(0x40FF5470)),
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
    // Дизайн 2.0: плоская почти-чёрная карточка с тонкой кромкой — как на главном экране
    // BlackDemon 2.0: почти-чёрная панель с тёплым низом и алой кромкой
    this.clip(shape)
        .background(androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(Color(0xFF120A0C), if (strong) Color(0xFF181013) else Color(0xFF0C0809), Color(0xFF130809))), shape)
        .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(Color(0x40FF2B4A), Color(0x14FF2B4A), Color(0x40FF2B4A))), shape)

/** Янтарная «жидкая» капсула: активная вкладка, главные кнопки. */
fun Modifier.liquidPill(shape: Shape = RoundedCornerShape(50)): Modifier =
    // BlackDemon 2.0: главная кнопка как «Подключиться» — тёмно-алое тело, яркая алая кромка, мягкий блик сверху
    this.clip(shape)
        .background(Brush.verticalGradient(listOf(Color(0xFF4A0C18), Color(0xFF240810), Color(0xFF14070A))), shape)
        .drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(listOf(Color(0x26FFFFFF), Color.Transparent), endY = size.height * 0.5f))
        }
        .border(1.5.dp, Brush.verticalGradient(listOf(Color(0xFFFF5470), Color(0xFFFF2B4A), Color(0xFFD1102E))), shape)

/** Фон v0.7: глубокий чёрный и «жар» за кнопкой — красное свечение по центру и слабые угли по краям (статично). */
/** Алая дымка для всплывающих окон — как фон главного экрана, но тише. */
@Composable
fun SheetSmoke() = androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
    val w = size.width; val h = size.height
    drawRect(Color(0xFF070506))
    drawCircle(Brush.radialGradient(listOf(Color(0x404A0A16), Color.Transparent), androidx.compose.ui.geometry.Offset(0f, h * 0.3f), w * 0.8f),
        w * 0.8f, androidx.compose.ui.geometry.Offset(0f, h * 0.3f))
    drawCircle(Brush.radialGradient(listOf(Color(0x334A0A16), Color.Transparent), androidx.compose.ui.geometry.Offset(w, h * 0.75f), w * 0.7f),
        w * 0.7f, androidx.compose.ui.geometry.Offset(w, h * 0.75f))
}

@Composable
fun GlassBackground(content: @Composable () -> Unit) {
    // Дизайн 2.0: чистый чёрный фон
    Box(Modifier.fillMaxSize().background(Color.Black)) { content() }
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
