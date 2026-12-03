package online.blackdemon.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Точка глобуса: широта/долгота в радианах и признак суши. */
private class Dot(val lat: Float, val lon: Float, val land: Boolean)

/** Грубые контуры материков (центр широта/долгота, полуоси в градусах) — для точечной «карты». */
private val LAND = arrayOf(
    floatArrayOf(50f, 15f, 40f, 16f), floatArrayOf(60f, 95f, 60f, 20f), floatArrayOf(45f, 60f, 25f, 15f),
    floatArrayOf(30f, 45f, 14f, 10f), floatArrayOf(8f, 20f, 30f, 28f), floatArrayOf(-20f, 25f, 18f, 15f),
    floatArrayOf(22f, 78f, 12f, 10f), floatArrayOf(35f, 105f, 22f, 14f), floatArrayOf(15f, 100f, 8f, 10f),
    floatArrayOf(64f, 25f, 12f, 8f), floatArrayOf(55f, -3f, 4f, 5f), floatArrayOf(-25f, 135f, 18f, 12f),
    floatArrayOf(45f, -100f, 45f, 20f), floatArrayOf(-15f, -60f, 20f, 25f), floatArrayOf(70f, -45f, 12f, 8f),
)

private fun isLand(la: Float, lo: Float): Boolean {
    for (e in LAND) {
        val d = ((lo - e[1] + 540f) % 360f) - 180f
        val x = d / e[2]; val y = (la - e[0]) / e[3]
        if (x * x + y * y < 1f) return true
    }
    return false
}

private val DOTS: List<Dot> by lazy {
    val out = ArrayList<Dot>(5000)
    var la = -84f
    while (la <= 84f) {
        val step = 3.2f / max(cos(la * PI / 180).toFloat(), 0.18f)
        var lo = -180f
        while (lo < 180f) {
            out += Dot((la * PI / 180).toFloat(), (lo * PI / 180).toFloat(), isLand(la, lo))
            lo += step
        }
        la += 3.2f
    }
    out
}

/**
 * Вращающийся точечный глобус с огненной кнопкой в центре.
 * Выкл — тусклый и медленный; подключение — быстрее и пульсирует; защищено — горит.
 * Рисуется пакетами точек (4 уровня яркости × суша/океан) — дёшево для батареи.
 */
@Composable
fun GlobePower(status: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val on = status == "connected"
    val busy = status == "connecting"
    val t = rememberInfiniteTransition(label = "globe")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(if (busy) 14_000 else 60_000, easing = LinearEasing)), label = "spin")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")
    val heat = when { on -> 1f; busy -> 0.55f + 0.35f * pulse; else -> 0.38f }
    val ember = BDColors.Red
    val buckets = remember { Array(8) { ArrayList<Offset>(800) } }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Canvas(Modifier.size(side)) {
            val c = center
            val r = size.minDimension * 0.46f
            // свечение за глобусом
            drawCircle(Brush.radialGradient(listOf(Color(0xFF7A1408).copy(alpha = 0.45f * heat), Color.Transparent), c, r * 1.15f), r * 1.15f, c)
            val lon0 = (spin * PI / 180).toFloat(); val lat0 = (22 * PI / 180).toFloat()
            val sLat0 = sin(lat0); val cLat0 = cos(lat0)
            buckets.forEach { it.clear() }
            for (d in DOTS) {
                val cLat = cos(d.lat); val sLat = sin(d.lat); val dl = d.lon - lon0
                val cosc = sLat0 * sLat + cLat0 * cLat * cos(dl)
                if (cosc <= 0f) continue
                val x = c.x + r * cLat * sin(dl)
                val y = c.y - r * (cLat0 * sLat - sLat0 * cLat * cos(dl))
                val level = (cosc * 3.999f).toInt().coerceIn(0, 3)
                buckets[(if (d.land) 4 else 0) + level] += Offset(x, y)
            }
            for (i in 0 until 8) {
                val land = i >= 4; val lvl = (i % 4 + 1) / 4f
                drawPoints(
                    buckets[i], PointMode.Points,
                    if (land) Color(0xFFFF7A4D).copy(alpha = (0.18f + 0.62f * lvl) * heat)
                    else ember.copy(alpha = (0.05f + 0.10f * lvl) * heat),
                    strokeWidth = (if (land) 2.6f else 1.7f).dp.toPx(), cap = StrokeCap.Round,
                )
            }
            // светящаяся кромка
            drawCircle(Brush.radialGradient(listOf(Color.Transparent, ember.copy(alpha = 0.30f * heat)), c, r * 1.02f), r * 1.02f, c)
            drawCircle(ember.copy(alpha = 0.18f * heat), r, c, style = Stroke(1.dp.toPx()))
            // кольца вокруг кнопки
            val core = side.toPx() * 0.17f
            drawCircle(ember.copy(alpha = (if (on) 0.16f else 0.08f) + 0.06f * pulse * (if (busy) 1 else 0)), core + 12.dp.toPx(), c)
            drawCircle(ember.copy(alpha = if (on) 0.08f else 0.04f), core + 26.dp.toPx(), c)
            drawCircle(Brush.radialGradient(listOf(ember.copy(alpha = 0.55f * heat), Color.Transparent), c, core * 2.4f), core * 2.4f, c)
        }
        // кнопка
        val coreDp = side * 0.34f
        Box(
            Modifier.size(coreDp).clip(CircleShape)
                .then(
                    if (on || busy) Modifier.background(Brush.radialGradient(listOf(Color(0xFFFF8A5C), ember, BDColors.GoldDeep)), CircleShape)
                    else Modifier.background(Brush.radialGradient(listOf(Color(0xFF4A2A26), Color(0xFF1E1110))), CircleShape)
                )
                .clickable(onClickLabel = if (on) "Отключить" else "Подключить", onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Color(0x8C140402), size.minDimension / 2 - 14.dp.toPx(), center, style = Stroke(3.dp.toPx()))
            }
            Icon(Icons.Rounded.PowerSettingsNew, if (on) "Отключить" else "Подключить", Modifier.size(coreDp * 0.42f),
                tint = if (on || busy) Color.White else Color(0xFFB9B1AB))
        }
    }
}
