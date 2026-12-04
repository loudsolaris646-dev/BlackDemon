package online.blackdemon.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Лучи короны: угол, длина (в радиусах диска), толщина, фаза мерцания. */
private class Ray(val a: Float, val len: Float, val w: Float, val phase: Float)

private val RAYS: List<Ray> by lazy {
    val rnd = Random(7)
    List(150) { Ray(rnd.nextFloat() * 2 * PI.toFloat(), 1.08f + rnd.nextFloat() * 0.85f, 1f + rnd.nextFloat() * 2.6f, rnd.nextFloat() * 6.28f) }
}

/** Огни ночного города по дуге горизонта: x 0..1, глубина 0..1, яркость. */
private val LIGHTS: List<Triple<Float, Float, Float>> by lazy {
    val rnd = Random(11)
    List(520) { Triple(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat()) }
}

/**
 * Кнопка-затмение BlackDemon.
 *  • выключено: светлый диск-«солнце», огни города яркие — ты на виду;
 *  • подключение: тень демона наползает на диск, корона разгорается;
 *  • защищено: полное затмение — алая корона мерцает, проступают рога, вспыхивают глаза.
 */
@Composable
fun GlobePower(status: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val on = status == "connected"
    val busy = status == "connecting"
    val t = rememberInfiniteTransition(label = "eclipse")
    val turn by t.animateFloat(0f, 360f, infiniteRepeatable(tween(90_000, easing = LinearEasing)), label = "turn")
    val flicker by t.animateFloat(0f, 2 * PI.toFloat(), infiniteRepeatable(tween(3_000, easing = LinearEasing)), label = "flicker")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")
    // 0 — солнце открыто, 1 — полное затмение
    val cover by animateFloatAsState(
        when { on -> 1f; busy -> 0.72f; else -> 0f }, tween(if (on) 700 else 1100, easing = FastOutSlowInEasing), label = "cover",
    )
    val haptic = LocalHapticFeedback.current
    // ударная волна в момент, когда защита встала (0 → 1 за 1,4 с)
    val wave = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(on) {
        if (on) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            wave.snapTo(0f); wave.animateTo(1f, tween(1_400, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
        }
    }
    // щит: появляется после подключения, сканирующий луч обходит его по кругу
    val shield by animateFloatAsState(if (on) 1f else 0f, tween(if (on) 900 else 400), label = "shield")
    val scan by t.animateFloat(0f, 360f, infiniteRepeatable(tween(4_200, easing = LinearEasing)), label = "scan")
    // подключение: орбиты «захвата» сходятся к диску
    val orbit by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1_300, easing = LinearEasing)), label = "orbit")
    val busyA by animateFloatAsState(if (busy) 1f else 0f, tween(350), label = "busy")

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Canvas(Modifier.size(side)) {
            val c = Offset(center.x, center.y - size.height * 0.04f)
            val r = size.minDimension * 0.22f
            val corona = cover * cover

            // огни ночного города по дуге горизонта
            val pts = ArrayList<Offset>(LIGHTS.size); val hot = ArrayList<Offset>(140)
            for ((u, v, b) in LIGHTS) {
                val x = size.width * (0.04f + 0.92f * u)
                val dx = (x - center.x) / (size.width * 0.62f)
                val arc = size.height * 0.93f - sqrt((1f - dx * dx).coerceAtLeast(0f)) * size.height * 0.07f
                val p = Offset(x, arc + v * size.height * 0.05f)
                if (b > 0.72f) hot += p else pts += p
            }
            val cityA = 0.35f + 0.45f * (1f - cover * 0.5f)
            drawPoints(pts, PointMode.Points, Color(0xFFFFC8D6).copy(alpha = 0.35f * cityA), 1.6.dp.toPx(), StrokeCap.Round)
            drawPoints(hot, PointMode.Points, Color(0xFFFF8FA3).copy(alpha = 0.85f * cityA), 2.6.dp.toPx(), StrokeCap.Round)

            // свечение: тёплое солнце → алая корона
            val glow = lerpColor(Color(0xFFFFE6D8), Color(0xFFFF2B4A), cover)
            drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.55f), glow.copy(alpha = 0.18f), Color(0x008C1A5A)), c, r * 2.3f), r * 2.3f, c)

            // лучи короны (медленно вращаются, мерцают)
            if (corona > 0.02f) rotate(turn, c) {
                for (ray in RAYS) {
                    val l = r * (1f + (ray.len - 1f) * (0.75f + 0.25f * sin(flicker + ray.phase)))
                    val s = Offset(c.x + cos(ray.a) * r, c.y + sin(ray.a) * r)
                    val e = Offset(c.x + cos(ray.a) * l, c.y + sin(ray.a) * l)
                    drawLine(
                        Brush.linearGradient(listOf(Color(0xFFFFE2E8).copy(alpha = 0.55f * corona), Color(0xFFFF2B4A).copy(alpha = 0.35f * corona), Color.Transparent), s, e),
                        s, e, ray.w.dp.toPx() * 0.8f, StrokeCap.Round,
                    )
                }
            }

            // щит защиты: шестигранные сегменты вокруг короны, по ним бежит сканирующий свет
            if (shield > 0.01f) drawShield(c, r * 1.62f, shield, scan, pulse)
            // подключение: три дуги-орбиты вращаются и сжимаются к диску
            if (busyA > 0.01f) for (i in 0 until 3) {
                val rr = r * (1.28f + 0.12f * i + 0.06f * sin(flicker * 2 + i))
                val start = orbit * (if (i % 2 == 0) 1f else -1.4f) + i * 120f
                drawArc(
                    Brush.sweepGradient(listOf(Color.Transparent, Color(0xFFFF5470).copy(alpha = 0.9f * busyA), Color.Transparent), c),
                    start, 70f, false, Offset(c.x - rr, c.y - rr), androidx.compose.ui.geometry.Size(rr * 2, rr * 2),
                    style = Stroke((2.4f - 0.5f * i).dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // диск солнца и кольцо света
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFBF7), Color(0xFFFFE0D2), Color(0xFFFFB4A4)), c, r), r, c)
            drawCircle(Color(0xFFFFF2F5).copy(alpha = 0.6f + 0.4f * corona), r * 1.01f, c, style = Stroke((2f + 1.5f * corona).dp.toPx()))

            // тень демона наползает слева направо
            // в покое тень спрятана за краем — появляется только при нажатии
            val shift = (1f - cover) * r * 3.2f
            if (cover > 0.01f) drawDemon(Offset(c.x - shift, c.y), r, cover, if (busy) pulse else 1f)
            else drawPower(c, r)

            // ударная волна подключения: два алых кольца расходятся от диска
            if (wave.value < 1f) for (k in 0 until 2) {
                val w = ((wave.value - k * 0.18f) / 0.82f).coerceIn(0f, 1f)
                if (w <= 0f || w >= 1f) continue
                val rr = r * (1f + 2.1f * w)
                drawCircle(Color(0xFFFF2B4A).copy(alpha = (1f - w) * 0.75f), rr, c, style = Stroke((6f * (1f - w) + 1f).dp.toPx()))
                drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color(0xFFFF5470).copy(alpha = 0.18f * (1f - w)), Color.Transparent), c, rr * 1.1f), rr * 1.1f, c)
            }
        }
        // кликабельная область — диск
        Box(
            Modifier.size(side * 0.5f).clip(CircleShape)
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (on) "Выйти из тени" else "Уйти в тень") {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick()
                },
        )
    }
}

/** Щит: 12 сегментов по кругу, сканирующий свет и мягкое дыхание — «защищено». */
private fun DrawScope.drawShield(c: Offset, rr: Float, a: Float, scan: Float, pulse: Float) {
    val seg = 12
    val gap = 6f
    val sweep = 360f / seg - gap
    for (i in 0 until seg) {
        val start = i * 360f / seg - 90f + gap / 2
        val mid = start + sweep / 2 + 90f
        // насколько сегмент близко к лучу сканера
        var d = ((mid - scan) % 360f + 360f) % 360f
        if (d > 180f) d = 360f - d
        val lit = (1f - d / 70f).coerceIn(0f, 1f)
        val alpha = a * (0.16f + 0.08f * pulse + 0.66f * lit)
        drawArc(
            Color(0xFFFF2B4A).copy(alpha = alpha), start, sweep * a, false,
            Offset(c.x - rr, c.y - rr), androidx.compose.ui.geometry.Size(rr * 2, rr * 2),
            style = Stroke((2f + 2.2f * lit).dp.toPx(), cap = StrokeCap.Butt),
        )
    }
    // внутренняя тонкая окружность щита
    drawCircle(Color(0xFFFF8FA3).copy(alpha = 0.10f * a), rr * 0.93f, c, style = Stroke(1.dp.toPx()))
}

/** Чёрный диск демона с рогами и глазами. */
private fun DrawScope.drawDemon(m: Offset, r: Float, cover: Float, eyePulse: Float) {
    val k = r / 17f
    fun p(x: Float, y: Float) = Offset(m.x + x * k, m.y + y * k)
    val horns = Path()
    for (s in listOf(1f, -1f)) {
        val a = p(5.9f * s, -15.8f); horns.moveTo(a.x, a.y)
        val c1 = p(9.4f * s, -21.2f); val c2 = p(12.7f * s, -23.5f); val e1 = p(10.5f * s, -27.5f)
        horns.cubicTo(c1.x, c1.y, c2.x, c2.y, e1.x, e1.y)
        val c3 = p(16.2f * s, -23f); val c4 = p(14.5f * s, -17f); val e2 = p(11.6f * s, -12.2f)
        horns.cubicTo(c3.x, c3.y, c4.x, c4.y, e2.x, e2.y)
        horns.close()
    }
    // рога — силуэт на фоне короны, видны по мере затмения
    drawPath(horns, Color(0xFF020103).copy(alpha = (cover * 1.4f - 0.2f).coerceIn(0f, 1f)))
    drawCircle(Color(0xFF020103), r * 0.985f, m)
    // глаза
    val eyeA = ((cover - 0.45f) / 0.55f).coerceIn(0f, 1f) * (0.6f + 0.4f * eyePulse)
    if (eyeA > 0f) {
        val eyes = Path()
        for (s in listOf(1f, -1f)) {
            val a = p(2f * s, -0.9f); eyes.moveTo(a.x, a.y)
            val b = p(8.2f * s, -3.4f); eyes.lineTo(b.x, b.y)
            val q = p(7.1f * s, 0.9f); val e = p(2.4f * s, 0.4f); eyes.quadraticBezierTo(q.x, q.y, e.x, e.y)
            eyes.close()
        }
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFF2B4A).copy(alpha = 0.45f * eyeA), Color.Transparent), m, r * 0.7f), r * 0.7f, m)
        drawPath(eyes, Color(0xFFFF2B4A).copy(alpha = eyeA))
    }
    // тонкий значок питания
    val pc = Offset(m.x, m.y + r * 0.45f)
    val pr = r * 0.16f
    drawArc(Color.White.copy(alpha = 0.28f), -50f, 280f, false, Offset(pc.x - pr, pc.y - pr), androidx.compose.ui.geometry.Size(pr * 2, pr * 2),
        style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    drawLine(Color.White.copy(alpha = 0.28f), Offset(pc.x, pc.y - pr * 1.35f), Offset(pc.x, pc.y - pr * 0.2f), 2.dp.toPx(), StrokeCap.Round)
}

/** Значок питания на открытом «солнце» — тёмный, тонкий. */
private fun DrawScope.drawPower(c: Offset, r: Float) {
    val pr = r * 0.3f
    val col = Color(0xFF3C1E28).copy(alpha = 0.55f)
    drawArc(col, -50f, 280f, false, Offset(c.x - pr, c.y - pr), androidx.compose.ui.geometry.Size(pr * 2, pr * 2),
        style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    drawLine(col, Offset(c.x, c.y - pr * 1.35f), Offset(c.x, c.y - pr * 0.2f), 2.5.dp.toPx(), StrokeCap.Round)
}

private fun lerpColor(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, a.alpha + (b.alpha - a.alpha) * t,
)
