package online.blackdemon.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import online.blackdemon.app.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Сота глобуса: широта/долгота в радианах и признак суши. */
private class Cell(val lat: Float, val lon: Float, val land: Boolean)

/** Грубые контуры материков (центр широта/долгота, полуоси в градусах). */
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

/** Сетка сот: ряды со сдвигом на полшага — как в настоящем улье. */
private val CELLS: List<Cell> by lazy {
    val out = ArrayList<Cell>(3000)
    val step = 4.4f
    var la = -80f; var row = 0
    while (la <= 80f) {
        val k = step / max(cos(la * PI / 180).toFloat(), 0.2f)
        var lo = -180f + if (row % 2 == 1) k / 2 else 0f
        while (lo < 180f) { out += Cell((la * PI / 180).toFloat(), (lo * PI / 180).toFloat(), isLand(la, lo)); lo += k }
        la += step; row++
    }
    out
}

/** Шестигранник (остриём вверх) в путь. */
private fun Path.hex(cx: Float, cy: Float, r: Float) {
    for (i in 0..5) {
        val a = PI / 3 * i - PI / 2
        val x = cx + r * cos(a).toFloat(); val y = cy + r * sin(a).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun hexPath(c: Offset, r: Float) = Path().apply { hex(c.x, c.y, r) }

/**
 * Глобус-улей с щитом шершня в центре.
 *  • суша — янтарные соты, океан — тусклые точки; глобус медленно вращается;
 *  • при подключении вокруг щита быстро кружит рой, щит пульсирует;
 *  • под щитом рой летает спокойно и щит горит; выключено — всё приглушено.
 */
@Composable
fun GlobePower(status: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val on = status == "connected"
    val busy = status == "connecting"
    val t = rememberInfiniteTransition(label = "hive")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(if (busy) 16_000 else 70_000, easing = LinearEasing)), label = "spin")
    val swarm by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(if (busy) 2_400 else 9_000, easing = LinearEasing)), label = "swarm")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")
    val heat = when { on -> 1f; busy -> 0.6f + 0.3f * pulse; else -> 0.4f }
    val amber = BDColors.Red
    val ocean = remember { ArrayList<Offset>(2000) }
    val gray = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.15f) }) }
    // тактильный отклик: лёгкий щелчок при нажатии и «удар жала» при подключении
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    androidx.compose.runtime.LaunchedEffect(on) {
        if (on) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
    }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Canvas(Modifier.size(side)) {
            val c = center
            val r = size.minDimension * 0.46f
            drawCircle(Brush.radialGradient(listOf(Color(0xFF8C5000).copy(alpha = 0.40f * heat), Color.Transparent), c, r * 1.15f), r * 1.15f, c)

            val lon0 = (spin * PI / 180).toFloat(); val lat0 = (24 * PI / 180).toFloat()
            val sLat0 = sin(lat0); val cLat0 = cos(lat0)
            val landHi = Path(); val landLo = Path()
            ocean.clear()
            val cellR = r * 0.034f
            for (cell in CELLS) {
                val cLat = cos(cell.lat); val sLat = sin(cell.lat); val dl = cell.lon - lon0
                val cosc = sLat0 * sLat + cLat0 * cLat * cos(dl)
                if (cosc <= 0.02f) continue
                val x = c.x + r * cLat * sin(dl)
                val y = c.y - r * (cLat0 * sLat - sLat0 * cLat * cos(dl))
                if (cell.land) (if (cosc > 0.55f) landHi else landLo).hex(x, y, cellR * (0.45f + 0.55f * cosc))
                else ocean += Offset(x, y)
            }
            drawPoints(ocean, PointMode.Points, amber.copy(alpha = 0.10f * heat), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawPath(landLo, Color(0xFFFFB300).copy(alpha = 0.35f * heat))
            drawPath(landHi, Color(0xFFFFC21A).copy(alpha = 0.80f * heat))
            drawPath(landHi, Color(0xFFFFE27A).copy(alpha = 0.35f * heat), style = Stroke(0.8.dp.toPx()))
            // светящаяся кромка улья
            drawCircle(Brush.radialGradient(listOf(Color.Transparent, amber.copy(alpha = 0.30f * heat)), c, r * 1.02f), r * 1.02f, c)

            // рой вокруг щита
            if (on || busy) {
                val n = 22
                for (i in 0 until n) {
                    val dir = if (i % 2 == 0) 1f else -0.8f
                    val ph = swarm * dir + i * (2 * PI / n).toFloat()
                    val orbit = r * (0.42f + 0.10f * sin(i * 1.7f + swarm * 2))
                    for (k in 3 downTo 0) {         // короткий хвост у каждой «осы»
                        val back = ph - k * 0.07f * (if (dir > 0) 1f else -1f)
                        val q = Offset(c.x + orbit * cos(back), c.y + orbit * 0.82f * sin(back))
                        drawCircle(Color(0xFFFFD54A).copy(alpha = (0.75f - k * 0.18f) * heat), (2.6f - k * 0.5f).dp.toPx(), q)
                    }
                    drawCircle(Color(0xFFFFF3C4).copy(alpha = 0.9f * heat), 1.4.dp.toPx(), Offset(c.x + orbit * cos(ph), c.y + orbit * 0.82f * sin(ph)))
                }
            }
            // свечение и кольца-соты вокруг щита
            val shieldR = side.toPx() * 0.22f
            drawCircle(Brush.radialGradient(listOf(amber.copy(alpha = 0.55f * heat), Color.Transparent), c, shieldR * 2.0f), shieldR * 2.0f, c)
            drawPath(hexPath(c, shieldR * 1.22f), amber.copy(alpha = (if (on) 0.35f else 0.15f) + if (busy) 0.25f * pulse else 0f), style = Stroke(1.5.dp.toPx()))
            drawPath(hexPath(c, shieldR * 1.42f), amber.copy(alpha = if (on) 0.14f else 0.06f), style = Stroke(1.dp.toPx()))
        }

        // щит-кнопка
        val shield = side * 0.44f
        Box(
            Modifier.size(shield).clip(HexShape)
                .background(Brush.verticalGradient(listOf(Color(0xFF2A1C04), Color(0xFF0B0804))))
                .clickable(onClickLabel = if (on) "Отключить" else "Подключить") {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val rr = size.minDimension / 2
                drawPath(
                    hexPath(center, rr - 2.5.dp.toPx()),
                    if (on || busy) Brush.linearGradient(listOf(Color(0xFFFFE27A), Color(0xFFFFB300), Color(0xFFFF6A00)))
                    else Brush.linearGradient(listOf(Color(0xFF6B6150), Color(0xFF3A3328))),
                    alpha = if (busy) 0.55f + 0.45f * pulse else 1f,
                    style = Stroke(4.dp.toPx()),
                )
                drawPath(hexPath(center, rr * 0.80f), Color(0x40FFB300), style = Stroke(1.2.dp.toPx()))
            }
            Image(
                painterResource(R.drawable.ic_logo), if (on) "Отключить" else "Подключить",
                Modifier.size(shield * 0.66f).alpha(if (on || busy) 1f else 0.55f),
                colorFilter = if (on || busy) null else gray,
            )
        }
    }
}
