package online.blackdemon.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import online.blackdemon.app.R
import online.blackdemon.app.UiState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Секунды с начала показа — общий «часовой механизм» анимаций (идёт только пока экран виден). */
@Composable
fun rememberClock(): androidx.compose.runtime.State<Float> {
    val t = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var start = -1L
        while (true) withFrameNanos { n -> if (start < 0) start = n; t.floatValue = (n - start) / 1e9f }
    }
    return t
}

/** Адский фон: скалы, дым, алые молнии; молнии изредка вспыхивают. */
@Composable
fun HellBackground(on: Boolean, clock: androidx.compose.runtime.State<Float>) {
    val img = ImageBitmap.imageResource(R.drawable.bd_hell)
    val heat by animateFloatAsState(if (on) 1f else 0.75f, tween(900), label = "hell")
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color.Black)
        // картинка по ширине экрана, сверху
        val k = size.width / img.width
        val h = (img.height * k).toInt()
        drawImage(img, dstSize = IntSize(size.width.toInt(), h), alpha = heat)
        // вспышка молний: короткий двойной всполох раз в ~6 с
        val t = clock.value
        val ph = (t % 6.3f)
        val flash = when {
            ph < 0.08f -> ph / 0.08f
            ph < 0.18f -> 1f - (ph - 0.08f) / 0.1f
            ph in 0.26f..0.32f -> 0.6f
            else -> 0f
        }
        if (flash > 0f) drawImage(img, dstSize = IntSize(size.width.toInt(), h), alpha = 0.55f * flash, blendMode = BlendMode.Plus)
        // дыхание зарева
        val c = Offset(size.width / 2, h * 0.36f)
        val b = 0.25f + 0.08f * sin(t * 1.3f)
        drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = b * heat), Color.Transparent), c, size.width * 0.55f), size.width * 0.55f, c)
    }
}

/**
 * Центральное 3D-ядро: хрустальный щит и стеклянная сфера, внутри — объёмный демон.
 * Демон парит и медленно поворачивается, глаза горят и моргают, вокруг вращаются огненные кольца,
 * снизу поднимаются угли. Отключено — тлеет; подключение — кольца разгоняются; защищено — пылает.
 */
@Composable
fun DemonCore(status: String, clock: androidx.compose.runtime.State<Float>, modifier: Modifier, onClick: () -> Unit) {
    val on = status == "connected"; val busy = status == "connecting"
    val heat by animateFloatAsState(if (on) 1f else if (busy) 0.8f else 0.5f, tween(800), label = "heat")
    val speedTarget = if (busy) 3.2f else if (on) 1f else 0.45f
    val speed by animateFloatAsState(speedTarget, tween(900), label = "ring")
    val curSpeed by rememberUpdatedState(speed)
    // фаза колец копится с переменной скоростью (без рывков при смене статуса)
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = -1L
        while (true) withFrameNanos { n -> if (last > 0) phase.floatValue += (n - last) / 1e9f * curSpeed; last = n }
    }
    val core = ImageBitmap.imageResource(R.drawable.bd_core)
    val demon = ImageBitmap.imageResource(R.drawable.bd_demon3d)
    val haptic = LocalHapticFeedback.current

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side: Dp = min(maxWidth.value, maxHeight.value * 1.08f).dp
        Box(Modifier.size(side), contentAlignment = Alignment.Center) {
            // 1) свечение, задние половины колец, щит со сферой
            Canvas(Modifier.fillMaxSize()) {
                val t = clock.value
                val c = Offset(size.width / 2, size.height * 0.52f)
                val pulse = 0.5f + 0.5f * sin(t * (if (busy) 6f else 1.6f))
                drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = 0.30f * heat + 0.10f * pulse * heat), Color.Transparent), c, size.width * 0.62f),
                    size.width * 0.62f, c)
                rings(this, c, phase.floatValue, heat, front = false)
            }
            // щит и сфера отдельным слоем: блик ложится только на хрусталь
            Canvas(Modifier.fillMaxSize()) {
                val t = clock.value
                drawImage(core, dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = 0.55f + 0.45f * heat)
                // блик пробегает по хрусталю раз в 4 с (обрезан контуром щита)
                val w = size.width; val h = size.height
                val shield = Path().apply {
                    moveTo(0.5f * w, 0.04f * h); lineTo(0.86f * w, 0.17f * h); lineTo(0.88f * w, 0.52f * h)
                    lineTo(0.5f * w, 0.97f * h); lineTo(0.12f * w, 0.52f * h); lineTo(0.14f * w, 0.17f * h); close()
                }
                val sw = ((t * 0.25f) % 1f) * 1.8f - 0.4f
                clipPath(shield) {
                    drawRect(Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.10f * heat), Color.Transparent),
                        Offset(w * (sw - 0.15f), 0f), Offset(w * (sw + 0.15f), h * 0.6f),
                    ))
                }
            }
            // 2) демон: парит и покачивается в 3D, глаза горят
            Box(
                Modifier.size(side * 0.64f).graphicsLayer {
                    val t = clock.value
                    translationY = -side.toPx() * 0.05f + sin(t * 1.4f) * side.toPx() * 0.012f
                    rotationY = sin(t * 0.55f) * (if (busy) 16f else 11f)
                    rotationX = sin(t * 0.8f + 1f) * 3f
                    cameraDistance = 14f * density
                }.clip(CircleShape).clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                ) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val t = clock.value
                    drawImage(demon, dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = 0.75f + 0.25f * heat)
                    // глаза: тлеют, на подключении мерцают, при защите — раскалены. Моргание раз в ~5 с.
                    val blinkPh = t % 5.2f
                    val blink = if (blinkPh < 0.12f) abs(blinkPh - 0.06f) / 0.06f else 1f
                    val flicker = if (busy) 0.6f + 0.4f * abs(sin(t * 17f)) else 1f
                    val glow = (0.35f + 0.65f * heat) * blink * flicker
                    eyes(this, glow, on)
                }
            }
            // 3) передние половины колец и угли
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2, size.height * 0.52f)
                rings(this, c, phase.floatValue, heat, front = true)
                embers(this, clock.value, heat)
            }
        }
    }
}

private fun eyes(ds: DrawScope, glow: Float, hot: Boolean) = with(ds) {
    val k = size.width / 100f
    fun tri(a: Offset, b: Offset, c: Offset) = Path().apply { moveTo(a.x * k, a.y * k); lineTo(b.x * k, b.y * k); lineTo(c.x * k, c.y * k); close() }
    val l = tri(Offset(32f, 52f), Offset(46f, 57f), Offset(41f, 60f))
    val r = tri(Offset(68f, 52f), Offset(54f, 57f), Offset(59f, 60f))
    for ((p, cx) in listOf(l to 40f, r to 60f)) {
        val c = Offset(cx * k, 56.5f * k)
        drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = 0.85f * glow), Color.Transparent), c, 14f * k), 14f * k, c)
        drawPath(p, BDColors.Red.copy(alpha = glow), style = Stroke(2.2f * k))
        drawPath(p, (if (hot) Color(0xFFFFE6EA) else Color(0xFFFF5A6E)).copy(alpha = glow))
    }
}

/** Два наклонённых огненных кольца; front=false рисует дальнюю половину (за демоном), true — ближнюю. */
private fun rings(ds: DrawScope, c: Offset, phase: Float, heat: Float, front: Boolean) = with(ds) {
    data class Ring(val rx: Float, val ry: Float, val tilt: Float, val w: Float, val k: Float)
    val list = listOf(Ring(0.50f, 0.13f, -16f, 2.6f, 1f), Ring(0.44f, 0.20f, 12f, 1.6f, -0.7f))
    list.forEachIndexed { i, r ->
        val rx = size.width * r.rx; val ry = size.width * r.ry
        rotate(r.tilt, c) {
            val rect = Rect(c.x - rx, c.y - ry, c.x + rx, c.y + ry)
            val start = if (front) 0f else 180f
            // ровная дуга
            drawArc(BDColors.Red.copy(alpha = (0.25f + 0.35f * heat) * (if (front) 1f else 0.55f)), start, 180f, false,
                rect.topLeft, rect.size, style = Stroke(r.w.dp.toPx(), cap = StrokeCap.Round))
            drawArc(BDColors.Red.copy(alpha = 0.10f * heat), start, 180f, false, rect.topLeft, rect.size, style = Stroke((r.w * 4).dp.toPx()))
            // бегущая «комета» по кольцу
            val a = ((phase * 90f * r.k + i * 140f) % 360f + 360f) % 360f
            val inFront = a in 0f..180f
            if (inFront == front) {
                val sweep = 70f
                drawArc(
                    Brush.sweepGradient(listOf(Color.Transparent, Color(0xFFFF6A3D).copy(alpha = heat), Color.White.copy(alpha = heat)), c),
                    a - sweep, sweep, false, rect.topLeft, rect.size, style = Stroke((r.w + 1.4f).dp.toPx(), cap = StrokeCap.Round),
                )
                val rad = a / 180f * PI.toFloat()
                val p = Offset(c.x + rx * cos(rad), c.y + ry * sin(rad))
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = heat), BDColors.Red.copy(alpha = 0.6f * heat), Color.Transparent), p, 9.dp.toPx()), 9.dp.toPx(), p)
            }
        }
    }
}

/** Угли поднимаются от основания ядра. */
private fun embers(ds: DrawScope, t: Float, heat: Float) = with(ds) {
    for (i in 0 until 22) {
        val seed = i * 9301 + 49297
        val x0 = ((seed % 1000) / 1000f)
        val sp = 0.06f + ((seed / 7) % 100) / 1000f
        val ph = ((seed / 13) % 1000) / 1000f
        val life = ((t * sp + ph) % 1f)
        val x = size.width * (0.2f + 0.6f * x0) + sin(t * 1.3f + i) * 10.dp.toPx() * life
        val y = size.height * (0.95f - 0.85f * life)
        val a = (1f - life) * min(1f, life * 6f) * (0.35f + 0.65f * heat)
        val r = (1.2f + 1.6f * ((i % 3) / 2f)).dp.toPx()
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFB070).copy(alpha = a), BDColors.Red.copy(alpha = a * 0.5f), Color.Transparent), Offset(x, y), r * 3),
            r * 3, Offset(x, y))
    }
}

/** Кнопка питания: стеклянный диск, алое кольцо со свечением; при подключении по кольцу бежит дуга. */
@Composable
fun PowerButton(status: String, clock: androidx.compose.runtime.State<Float>, size: Dp, onClick: () -> Unit) {
    val on = status == "connected"; val busy = status == "connecting"
    val heat by animateFloatAsState(if (on) 1f else if (busy) 0.8f else 0.55f, tween(600), label = "pw")
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier.size(size).clip(CircleShape).clickable(onClickLabel = if (on) "Отключить" else "Подключить") {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick()
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center; val r = this.size.minDimension / 2f
            val t = clock.value
            drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = 0.45f * heat), Color.Transparent), c, r), r, c)
            val disc = r * 0.74f
            drawCircle(Brush.radialGradient(listOf(Color(0xFF2A0C12), Color(0xFF0B0507)), Offset(c.x, c.y - disc * 0.3f), disc * 1.2f), disc, c)
            drawCircle(Brush.sweepGradient(listOf(BDColors.Red, Color(0xFFFF6A7E), BDColors.Red, Color(0xFF7A0A1A), BDColors.Red), c),
                disc, c, alpha = 0.55f + 0.45f * heat, style = Stroke(3.dp.toPx()))
            drawCircle(BDColors.Red.copy(alpha = 0.25f * heat), disc + 3.dp.toPx(), c, style = Stroke(6.dp.toPx()))
            // стеклянный блик
            drawArc(Color.White.copy(alpha = 0.18f), 200f, 140f, false, Offset(c.x - disc * 0.8f, c.y - disc * 0.8f), Size(disc * 1.6f, disc * 1.6f),
                style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
            if (busy) drawArc(Brush.sweepGradient(listOf(Color.Transparent, Color.White), c), (t * 360f) % 360f, 100f, false,
                Offset(c.x - disc, c.y - disc), Size(disc * 2, disc * 2), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            // значок питания
            val ir = disc * 0.42f
            val col = if (on) Color.White else Color(0xFFF2E6E8)
            drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = 0.35f * heat), Color.Transparent), c, ir * 2f), ir * 2f, c)
            drawArc(col, -60f, 300f, false, Offset(c.x - ir, c.y - ir), Size(ir * 2, ir * 2), style = Stroke(3.2.dp.toPx(), cap = StrokeCap.Round))
            drawLine(col, Offset(c.x, c.y - ir * 1.2f), Offset(c.x, c.y - ir * 0.15f), 3.2.dp.toPx(), StrokeCap.Round)
        }
    }
}

// ── карта мира ─────────────────────────────────────────────

/** Карта в равнопромежуточной проекции: долгота −180…180, широта 84…−58 (как в bd_world). */
private const val LAT_TOP = 84f
private const val LAT_SPAN = 142f

/** Координаты стран (широта, долгота) по коду группы c-XX. */
val GEO = mapOf(
    "CA" to (45.4f to -75.7f), "US" to (39f to -98f), "DE" to (50.1f to 8.7f), "PL" to (52.2f to 21f), "NL" to (52.4f to 4.9f),
    "FI" to (60.2f to 24.9f), "FR" to (48.9f to 2.3f), "GB" to (51.5f to -0.1f), "SE" to (59.3f to 18f), "TR" to (41f to 29f),
    "KZ" to (43.2f to 76.9f), "JP" to (35.7f to 139.7f), "SG" to (1.3f to 103.8f), "WL" to (55.75f to 37.6f),
    "RU" to (55.75f to 37.6f), "LT" to (54.7f to 25.3f), "LV" to (56.9f to 24.1f), "EE" to (59.4f to 24.7f),
    "AT" to (48.2f to 16.4f), "CH" to (47.4f to 8.5f), "IT" to (45.5f to 9.2f), "ES" to (40.4f to -3.7f),
    "CZ" to (50.1f to 14.4f), "AE" to (25.2f to 55.3f), "HK" to (22.3f to 114.2f), "AM" to (40.2f to 44.5f),
    "GE" to (41.7f to 44.8f), "RS" to (44.8f to 20.5f), "BG" to (42.7f to 23.3f), "RO" to (44.4f to 26.1f), "HU" to (47.5f to 19f),
)

/** Узлы сети для декоративных дуг на большой карте. */
private val HUBS = listOf(40.7f to -74f, -23.5f to -46.6f, 25.2f to 55.3f, 1.3f to 103.8f, 35.7f to 139.7f, -33.9f to 151.2f,
    19.4f to -99.1f, 6.5f to 3.4f, 28.6f to 77.2f, 31.2f to 121.5f, 55.75f to 37.6f, 34f to -118.2f)

private fun codeOf(g: String) = if (g == "wl") "WL" else g.removePrefix("c-").uppercase()

/**
 * Светящаяся карта: материки с алым свечением побережий, огни городов, дуги от выбранной страны.
 * [zoom] — карточка сервера: крупно вокруг выбранной страны; иначе — весь мир.
 */
@Composable
fun GlowMap(s: UiState, clock: androidx.compose.runtime.State<Float>, modifier: Modifier, zoom: Boolean = false, fadeLeft: Boolean = false) {
    val img = ImageBitmap.imageResource(R.drawable.bd_world)
    val sel = GEO[codeOf(s.selected)] ?: GEO["DE"]!!
    val heat by animateFloatAsState(if (s.connected) 1f else 0.6f, tween(700), label = "map")
    Canvas(modifier.clip(RoundedCornerShape(14.dp))) {
        val t = clock.value
        val iw = img.width.toFloat(); val ih = img.height.toFloat()
        fun ix(lon: Float) = (lon + 180f) / 360f * iw
        fun iy(lat: Float) = (LAT_TOP - lat) / LAT_SPAN * ih
        // окно источника с пропорциями холста
        val aspect = size.width / size.height
        val (srcW, srcH) = if (zoom) { val w = iw * 75f / 360f; w to min(ih, w / aspect) } else {
            val h = min(ih * 0.9f, iw / aspect); (h * aspect) to h
        }
        val cx = if (zoom) ix(sel.second) else iw / 2f
        val cy = if (zoom) iy(sel.first) else ih * 0.45f
        val sx = (cx - srcW / 2f).coerceIn(0f, iw - srcW); val sy = (cy - srcH / 2f).coerceIn(0f, ih - srcH)
        val k = size.width / srcW
        fun pos(ll: Pair<Float, Float>) = Offset((ix(ll.second) - sx) * k, (iy(ll.first) - sy) * k)
        drawImage(img, IntOffset(sx.toInt(), sy.toInt()), IntSize(srcW.toInt(), srcH.toInt()),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = 0.7f + 0.3f * heat)

        val hub = pos(sel)
        val unit = if (zoom) size.height else size.width * 0.18f
        // дуги: к другим серверам и узлам сети; к Москве (вы) — с бегущими импульсами
        val targets = buildList {
            s.groups.forEach { g -> GEO[codeOf(g)]?.let { if (it != sel) add(it to 0.8f) } }
            if (!zoom) HUBS.forEach { if (it != sel) add(it to 0.4f) }
            add((55.75f to 37.6f) to 1f)
        }.distinctBy { it.first }
        targets.forEachIndexed { i, (ll, w) ->
            val p = pos(ll)
            val d = hypot(p.x - hub.x, p.y - hub.y)
            if (d < 4f) return@forEachIndexed
            val ctrl = Offset((p.x + hub.x) / 2f, min(p.y, hub.y) - d * 0.32f)
            val path = Path().apply { moveTo(hub.x, hub.y); quadraticTo(ctrl.x, ctrl.y, p.x, p.y) }
            drawPath(path, Color(0xFFFF4A2A).copy(alpha = 0.45f * w * heat), style = Stroke((if (zoom) 1.2f else 1f).dp.toPx()))
            drawCircle(Color(0xFFFF6A3D).copy(alpha = 0.9f * w), (if (zoom) 1.8f else 1.4f).dp.toPx(), p)
            // импульс вдоль дуги
            val u = ((t * 0.35f + i * 0.17f) % 1f)
            val q = Offset(
                (1 - u) * (1 - u) * hub.x + 2 * (1 - u) * u * ctrl.x + u * u * p.x,
                (1 - u) * (1 - u) * hub.y + 2 * (1 - u) * u * ctrl.y + u * u * p.y,
            )
            val rr = (if (zoom) 3.5f else 3f).dp.toPx()
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD39A).copy(alpha = heat * w), Color.Transparent), q, rr), rr, q)
        }
        // выбранная страна: раскалённый узел с пульсом
        val pulse = (t * 0.8f) % 1f
        val base = if (zoom) unit * 0.16f else unit * 0.07f
        drawCircle(Color(0xFFFF4A2A).copy(alpha = (1f - pulse) * 0.6f * heat), base * (1f + 3f * pulse), hub, style = Stroke(1.dp.toPx()))
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF1C0), Color(0xFFFF9A3A), BDColors.Red.copy(alpha = 0.5f), Color.Transparent), hub, base * 3f),
            base * 3f, hub)
        drawCircle(Color.White, base * 0.45f, hub)
        // мягкое затухание к левому краю (карта в карточке сервера)
        if (fadeLeft) {
            // карта растворяется в стекле карточки — без видимой рамки
            val bg = Color(0xFF0E070A)
            drawRect(Brush.horizontalGradient(listOf(bg, Color.Transparent), 0f, size.width * 0.45f))
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, bg), size.width * 0.85f, size.width))
            drawRect(Brush.verticalGradient(listOf(bg, Color.Transparent), 0f, size.height * 0.3f))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, bg), size.height * 0.7f, size.height))
        }
    }
}

@Suppress("unused") private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * max(0f, min(1f, f))
