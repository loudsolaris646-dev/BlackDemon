package online.blackdemon.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Стиль BlackDemon «Neon Hive»: чёрный фон с сотами и красно-оранжевым неоновым свечением,
 * тёмные карточки с горящей кромкой, светящееся кольцо подключения.
 */

private val CardFill = Brush.verticalGradient(listOf(Color(0xE6141418), Color(0xE60B0B0E)))
private val CardFillStrong = Brush.verticalGradient(listOf(Color(0xF21C1418), Color(0xF20E0B0D)))
private val NeonEdge = Brush.linearGradient(
    listOf(Color(0x99E5193C), Color(0x26FF5A36), Color(0x14FFFFFF), Color(0x66E5193C)),
    start = Offset.Zero, end = Offset.Infinite,
)
private val NeonEdgeStrong = Brush.linearGradient(
    listOf(Color(0xFFFF2A4D), Color(0x99FF5A36), Color(0x33E5193C), Color(0xCCFF2A4D)),
    start = Offset.Zero, end = Offset.Infinite,
)

/** Карточка: тёмная заливка + неоновая кромка. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(22.dp), strong: Boolean = false): Modifier =
    this.clip(shape).background(if (strong) CardFillStrong else CardFill, shape)
        .border(if (strong) 1.4.dp else 1.dp, if (strong) NeonEdgeStrong else NeonEdge, shape)

/** Фон: чёрный, соты с тлеющими гранями и неоновые свечения. */
@Composable
fun GlassBackground(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xFF050506)).drawBehind {
            fun glow(cx: Float, cy: Float, r: Float, c: Color) = drawCircle(
                Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(cx, cy), radius = r),
                radius = r, center = Offset(cx, cy),
            )
            glow(size.width * 0.5f, size.height * 0.30f, size.width * 0.85f, Color(0x40E5193C))
            glow(size.width * 1.0f, size.height * 0.05f, size.width * 0.6f, Color(0x30FF5A36))
            glow(0f, size.height * 0.75f, size.width * 0.7f, Color(0x26E5193C))
            // соты: ярче у центра экрана, тают к краям
            val r = 34.dp.toPx()
            val w = sqrt(3f) * r
            val h = 1.5f * r
            val stroke = Stroke(1.dp.toPx())
            var row = 0
            var y = -r
            while (y < size.height + r) {
                var x = if (row % 2 == 0) 0f else w / 2
                while (x < size.width + w) {
                    val p = Path()
                    for (i in 0..5) {
                        val a = Math.toRadians((60 * i - 30).toDouble())
                        val px = x + r * cos(a).toFloat(); val py = y + r * sin(a).toFloat()
                        if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                    }
                    p.close()
                    val dx = (x - size.width / 2) / size.width; val dy = (y - size.height * 0.3f) / size.height
                    val k = (1f - sqrt(dx * dx + dy * dy) * 1.6f).coerceIn(0.15f, 1f)
                    drawPath(p, Color(0xFFE5193C).copy(alpha = 0.10f * k), style = stroke)
                    x += w
                }
                y += h; row++
            }
        },
    ) { content() }
}

data class NavTab(val screen: Screen, val title: String, val icon: ImageVector)

val NAV_TABS = listOf(
    NavTab(Screen.HOME, "Главная", Icons.Rounded.Home),
    NavTab(Screen.PLANS, "Премиум", Icons.Rounded.WorkspacePremium),
    NavTab(Screen.ACCOUNT, "Кабинет", Icons.Outlined.AccountCircle),
    NavTab(Screen.SETTINGS, "Настройки", Icons.Outlined.Settings),
)

/** Нижнее меню: тёмная панель с неоновой кромкой, активная вкладка светится. */
@Composable
fun GlassNavBar(current: Screen, onSelect: (Screen) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().height(62.dp).glass(RoundedCornerShape(24.dp)).padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NAV_TABS.forEach { t ->
                val sel = t.screen == current
                val tint by animateColorAsState(if (sel) BDColors.Neon else BDColors.Text2, label = "tint")
                Column(
                    Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(18.dp))
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(t.screen) }
                        .drawBehind {
                            if (sel) drawCircle(
                                Brush.radialGradient(listOf(Color(0x55E5193C), Color.Transparent), center = Offset(size.width / 2, size.height * 0.35f), radius = size.width * 0.55f),
                                radius = size.width * 0.55f, center = Offset(size.width / 2, size.height * 0.35f),
                            )
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(t.icon, t.title, tint = tint, modifier = Modifier.size(23.dp))
                    Text(t.title, color = tint, fontSize = 10.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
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
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(line, color, style = Stroke(2.dp.toPx()))
    }
}
