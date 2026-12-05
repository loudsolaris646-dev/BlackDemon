package online.blackdemon.app.ui

import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.BuildConfig
import online.blackdemon.app.UiState
import online.blackdemon.app.core.groupFlag
import online.blackdemon.app.core.groupTitle

private val Panel = Color(0xFF0C0809)
private val Edge = Color(0x33FF2B4A)
private val Soft = Color(0xFFA9A4AA)
private val Ok = Color(0xFF3DDC84)

/** Панель BlackDemon 2.0: почти-чёрная, с алой кромкой и мягким алым отсветом снизу. */
private fun Modifier.demonPanel(r: Int = 24, hot: Boolean = false) = this
    .clip(RoundedCornerShape(r.dp))
    .background(Brush.verticalGradient(listOf(Color(0xFF120A0C), Panel, if (hot) Color(0xFF240910) else Color(0xFF140809))))
    .border(1.dp, Brush.verticalGradient(listOf(Color(0x40FF2B4A), Color(0x18FF2B4A), if (hot) Color(0x99FF2B4A) else Color(0x40FF2B4A))),
        RoundedCornerShape(r.dp))

/**
 * Главный экран BlackDemon 2.0 «Shadow Network»: логотип-демон, карточка сервера, кнопка-эмблема,
 * скорость и время, плашка защиты, «Сменить страну» и «Kill Switch», меню.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen3(s: UiState, vm: AppViewModel, open: (Screen) -> Unit) {
    var showCountries by remember { mutableStateOf(false) }
    var showWlRoute by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.connected) { while (s.connected) { now = System.currentTimeMillis(); delay(1000) } }
    val openCountries = { vm.measure(); vm.refreshNodes(); showCountries = true }

    Box(Modifier.fillMaxSize()) {
        val blur by animateFloatAsState(if (showCountries) 14f else 0f, tween(300), label = "blur")
        SmokeBackground(s.connected)
        Column(Modifier.fillMaxSize().blur(blur.dp).padding(horizontal = 16.dp)) {
            // ── шапка: демон + BLACKDEMON. SHADOW NETWORK
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(52.dp)) { drawDemon(this, glow = true) }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("BLACK", fontSize = 21.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = (-0.3).sp)
                        Text("DEMON.", fontSize = 21.sp, fontWeight = FontWeight.Black, color = BDColors.Red, letterSpacing = (-0.3).sp)
                    }
                    Text("SHADOW NETWORK", fontSize = 9.sp, color = Soft, letterSpacing = 3.sp, fontWeight = FontWeight.Medium)
                }
                RoundBtn(BDIcons.Gear, "Настройки") { open(Screen.PREFS) }
                Spacer(Modifier.width(8.dp))
                Box {
                    RoundBtn(BDIcons.Bell, "Уведомления") { open(Screen.NOTICES) }
                    if (s.unread > 0) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(8.dp).clip(CircleShape).background(BDColors.Red))
                }
            }
            s.update?.let { u -> Banner("Доступна версия ${u.versionName}", s.updateProgress?.let { "${(it * 100).toInt()}%" } ?: "Обновить") { vm.installUpdate() } }
            s.error?.let { Banner(it, "Диагностика") { vm.dismissError(); open(Screen.DIAG) } }

            // ── сервер
            ServerCard(s, openCountries)

            // ── кнопка-эмблема
            DemonButton(s.status, { vm.toggle() }, Modifier.weight(1f).fillMaxWidth())
            Text(
                when (s.status) { "connected" -> "Подключено"; "connecting" -> "Подключение…"; else -> "Отключено" },
                color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
            Text(
                when (s.status) {
                    "connected" -> "${s.netProfile.label} · " + if (s.mobileBoost) "настроено под сеть" else "нажмите, чтобы отключиться"
                    "connecting" -> s.activity.ifEmpty { "Подбираем лучший сервер" }
                    else -> "Нажмите для подключения · ${s.netProfile.label}"
                },
                color = Soft, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 12.dp),
            )

            // ── скорость и время
            val hist = s.downHistory
            Row(Modifier.fillMaxWidth().demonPanel(22).drawBehind { speedLine(hist) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Metric(BDIcons.Down, "%.2f".format(s.speedDown * 8 / 1_000_000.0), "Мбит/с", Modifier.weight(1f))
                VLine()
                Metric(BDIcons.Up, "%.2f".format(s.speedUp * 8 / 1_000_000.0), "Мбит/с", Modifier.weight(1f))
                VLine()
                Metric(BDIcons.Timer, if (s.connected) clock(now - (s.connectedAt ?: now)) else "00:00", "Время", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))

            // ── плашка защиты — только когда защищено (без красного «не защищена» на каждом открытии)
            androidx.compose.animation.AnimatedVisibility(s.connected) { Column { Row(
                Modifier.fillMaxWidth().demonPanel(20, hot = true).clickable { open(Screen.PROTECT) }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (s.connected) BDIcons.ShieldOk else BDIcons.Shield, null, Modifier.size(28.dp), tint = BDColors.Red)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (s.connected) "Ваша интернет-активность" else "Интернет-активность", color = Color.White, fontSize = 13.sp)
                    Row {
                        Text("полностью ", color = Color.White, fontSize = 13.sp)
                        Text(if (s.connected) "защищена" else "не защищена", color = if (s.connected) Ok else BDColors.Red,
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Icon(BDIcons.Chevron, null, Modifier.size(22.dp), tint = Color.White)
            }
            Spacer(Modifier.height(10.dp)) } }

            // ── две плитки
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigTile("Сменить страну", "Выбрать сервер", Modifier.weight(1f), openCountries) { WorldDots(s) }
                val wlOn = s.wlForce
                BigTile("Белые списки",
                    when { s.wlForce -> if (s.wlRoute == "blocked") "Включено · заблокир." else "Включено"; s.whitelistMode -> "Авто"; !s.wlAvailable -> "Сервер недоступен"; else -> "bs.blackdemon.online" },
                    Modifier.weight(1f),
                    { if (wlOn) vm.setWhitelistForce(false) else if (s.wlAvailable) showWlRoute = true else vm.setWhitelistForce(true) }) {
                    WlSwitch(wlOn, s.wlAvailable || wlOn)
                }
            }
            Spacer(Modifier.height(10.dp))
            DemonBar(onProtect = { open(Screen.PROTECT) }, onPlans = { open(Screen.PLANS) }, onProfile = { open(Screen.SETTINGS) })
        }
    }

    if (showWlRoute) WlRouteDialog(s.wlRoute, onPick = { r -> showWlRoute = false; vm.setWhitelistForce(true, r) },
        onApps = { showWlRoute = false; open(Screen.APPS) }, onClose = { showWlRoute = false })

    if (showCountries) {
        ModalBottomSheet(
            onDismissRequest = { showCountries = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = BDColors.Sheet,
        ) { Compact { CountriesSheet(s, vm) { showCountries = false } } }
    }
}

/** Дымка: алые клубы по краям экрана; при защите чуть ярче. */
@Composable
private fun SmokeBackground(on: Boolean) {
    val a by animateFloatAsState(if (on) 1f else 0.7f, tween(900), label = "smoke")
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color.Black)
        val w = size.width; val h = size.height
        drawCircle(Brush.radialGradient(listOf(Color(0xFF5A0A18).copy(alpha = 0.55f * a), Color.Transparent), Offset(w * 0.1f, h * 0.42f), w * 0.7f), w * 0.7f, Offset(w * 0.1f, h * 0.42f))
        drawCircle(Brush.radialGradient(listOf(Color(0xFF5A0A18).copy(alpha = 0.45f * a), Color.Transparent), Offset(w * 0.95f, h * 0.5f), w * 0.6f), w * 0.6f, Offset(w * 0.95f, h * 0.5f))
        drawCircle(Brush.radialGradient(listOf(Color(0xFF3A0610).copy(alpha = 0.5f * a), Color.Transparent), Offset(w * 0.5f, h * 0.05f), w * 0.8f), w * 0.8f, Offset(w * 0.5f, h * 0.05f))
    }
}

@Composable
private fun RoundBtn(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(42.dp).clip(CircleShape).background(Panel).border(1.dp, Edge, CircleShape).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(21.dp), tint = Color.White) }

@Composable
private fun Banner(text: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).demonPanel(16, hot = true).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(action, color = BDColors.Neon, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ServerCard(s: UiState, onClick: () -> Unit) {
    val g = s.selected
    Row(
        Modifier.fillMaxWidth().demonPanel(22).clickable(onClickLabel = "Выбрать сервер", onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.animation.AnimatedContent(g, label = "flag") { gg ->
            Box(Modifier.size(width = 46.dp, height = 34.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF1A1416)), contentAlignment = Alignment.Center) {
                Text(if (gg.isEmpty()) "🌐" else groupFlag(gg), fontSize = 26.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (g.isEmpty()) "Авто" else groupTitle(g), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(BDIcons.ChevronDown, null, Modifier.size(20.dp), tint = Soft)
            }
            Text(
                when {
                    s.status == "connecting" -> s.activity.ifEmpty { "Подключаемся…" }
                    s.pinned -> "Выбран вручную"
                    g.isNotEmpty() && g == s.best -> "Лучший сервер"
                    else -> "Автовыбор"
                },
                color = Soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        SignalBars(s.pings[g])
        Spacer(Modifier.width(6.dp))
        Text(s.pings[g]?.let { "$it ms" } ?: "— ms", color = Color.White, fontSize = 14.sp)
    }
}

/** Сигнал: 4 столбика, цвет по пингу. */
@Composable
fun SignalBars(ping: Int?, modifier: Modifier = Modifier) {
    val lvl = when { ping == null -> 0; ping < 80 -> 4; ping < 150 -> 3; ping < 250 -> 2; else -> 1 }
    val col = when { lvl >= 3 -> Ok; lvl == 2 -> BDColors.Yellow; else -> BDColors.Red }
    Canvas(modifier.size(width = 16.dp, height = 13.dp)) {
        val bw = size.width / 5.5f
        for (i in 0 until 4) {
            val h = size.height * (0.35f + 0.65f * (i + 1) / 4f)
            drawRoundRect(if (i < lvl) col else Color(0x33FFFFFF), Offset(i * bw * 1.45f, size.height - h), Size(bw, h),
                androidx.compose.ui.geometry.CornerRadius(1.5f, 1.5f))
        }
    }
}

/**
 * Кнопка-эмблема: тёмный диск, алое кольцо и свечение, в центре — демон.
 * Подключение: по кольцу бежит дуга, демон «дышит». Защита: кольцо и глаза горят, волна при включении.
 */
@Composable
private fun DemonButton(status: String, onClick: () -> Unit, modifier: Modifier) {
    val on = status == "connected"; val busy = status == "connecting"
    var spin = 0f; var pulse = 0f
    if (busy || on) {
        val t = rememberInfiniteTransition(label = "core")
        if (busy) spin = t.animateFloat(0f, 360f, infiniteRepeatable(tween(1_200, easing = LinearEasing)), label = "spin").value
        pulse = t.animateFloat(0f, 1f, infiniteRepeatable(tween(if (busy) 700 else 2_400), RepeatMode.Reverse), label = "pulse").value
    }
    val heat by animateFloatAsState(if (on) 1f else if (busy) 0.7f else 0.45f, tween(700), label = "heat")
    val haptic = LocalHapticFeedback.current
    val wave = remember { Animatable(1f) }
    LaunchedEffect(on) { if (on) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); wave.snapTo(0f); wave.animateTo(1f, tween(1_300, easing = LinearOutSlowInEasing)) } }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * 0.92f
        Canvas(Modifier.size(side)) {
            val c = center; val r = size.minDimension / 2f * 0.78f
            // внешнее свечение
            drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = 0.38f * heat + 0.1f * pulse), Color.Transparent), c, r * 1.32f), r * 1.32f, c)
            // диск
            drawCircle(Brush.radialGradient(listOf(Color(0xFF1C0A0F), Color(0xFF070405)), c, r), r, c)
            drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = 0.22f * heat), Color.Transparent), Offset(c.x, c.y + r * 0.2f), r * 0.85f), r, c)
            // кольца: тёмное внешнее и алое светящееся
            drawCircle(Color(0xFF1A1012), r * 1.05f, c, style = Stroke(6.dp.toPx()))
            drawCircle(BDColors.Red.copy(alpha = 0.25f + 0.55f * heat), r * 0.97f, c, style = Stroke(3.dp.toPx()))
            drawCircle(BDColors.Red.copy(alpha = 0.18f * heat), r * 0.97f, c, style = Stroke(10.dp.toPx()))
            if (busy) drawArc(Brush.sweepGradient(listOf(Color.Transparent, BDColors.Neon, Color.White), c), spin, 90f, false,
                Offset(c.x - r * 0.97f, c.y - r * 0.97f), Size(r * 1.94f, r * 1.94f), style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
            // стеклянный блик
            drawOval(Brush.verticalGradient(listOf(Color(0x1AFFFFFF), Color.Transparent), c.y - r * 0.9f, c.y - r * 0.6f),
                Offset(c.x - r * 0.4f, c.y - r * 0.9f), Size(r * 0.8f, r * 0.3f))
            // демон
            val d = r * 1.15f
            translate(c.x - d / 2, c.y - d / 2) { scale(d / 100f, d / 100f, Offset.Zero) { drawDemonShape(this, 0.55f + 0.45f * heat, on || busy) } }
            // волна
            if (wave.value < 1f) drawCircle(BDColors.Red.copy(alpha = (1f - wave.value) * 0.7f), r * (1f + 0.5f * wave.value), c,
                style = Stroke((5f * (1f - wave.value) + 1f).dp.toPx()))
        }
        Box(Modifier.size(side * 0.75f).clip(CircleShape)
            .clickable(onClickLabel = if (on) "Отключить" else "Подключить") { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() })
    }
}

/** Логотип-демон в шапке. */
private fun drawDemon(ds: DrawScope, glow: Boolean) = with(ds) {
    if (glow) drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = 0.35f), Color.Transparent)), size.minDimension / 2f)
    scale(size.minDimension / 100f, size.minDimension / 100f, Offset.Zero) { drawDemonShape(this, 1f, true) }
}

/**
 * Демон-маска BlackDemon (в квадрате 100×100): рога, гребень, маска-щит, горящие глаза.
 * [heat] — яркость красного, [eyes] — горят ли глаза.
 */
private fun drawDemonShape(ds: DrawScope, heat: Float, eyes: Boolean) = with(ds) {
    val red = Brush.verticalGradient(listOf(Color(0xFFFF4D63), Color(0xFFD1102E), Color(0xFF6E0716)), 8f, 92f)
    val dark = Color(0xFF0A0406)
    // рога
    val horns = Path().apply {
        moveTo(33f, 40f); cubicTo(20f, 34f, 12f, 22f, 14f, 6f); cubicTo(20f, 20f, 30f, 27f, 41f, 30f); close()
        moveTo(67f, 40f); cubicTo(80f, 34f, 88f, 22f, 86f, 6f); cubicTo(80f, 20f, 70f, 27f, 59f, 30f); close()
    }
    drawPath(horns, red, alpha = heat)
    // маска
    val mask = Path().apply {
        moveTo(50f, 24f); lineTo(70f, 34f); lineTo(73f, 52f); lineTo(64f, 72f); lineTo(50f, 90f)
        lineTo(36f, 72f); lineTo(27f, 52f); lineTo(30f, 34f); close()
    }
    drawPath(mask, red, alpha = heat)
    // гребень
    val crest = Path().apply { moveTo(50f, 8f); lineTo(54f, 34f); lineTo(50f, 44f); lineTo(46f, 34f); close() }
    drawPath(crest, Brush.verticalGradient(listOf(Color.White, Color(0xFFFF5470)), 8f, 44f), alpha = heat)
    // тёмные прорези: скулы и пасть
    val cut = Path().apply {
        moveTo(50f, 46f); lineTo(58f, 62f); lineTo(50f, 82f); lineTo(42f, 62f); close()
    }
    drawPath(cut, dark)
    val brow = Path().apply {
        moveTo(30f, 44f); lineTo(46f, 50f); lineTo(44f, 54f); lineTo(31f, 50f); close()
        moveTo(70f, 44f); lineTo(54f, 50f); lineTo(56f, 54f); lineTo(69f, 50f); close()
    }
    drawPath(brow, dark)
    // глаза
    val eye = Path().apply {
        moveTo(33f, 54f); lineTo(45f, 57f); lineTo(39f, 61f); close()
        moveTo(67f, 54f); lineTo(55f, 57f); lineTo(61f, 61f); close()
    }
    if (eyes) drawPath(eye, Color.White.copy(alpha = 0.35f), style = Stroke(3f))
    drawPath(eye, if (eyes) Color(0xFFFFE3E8) else Color(0xFF3A0A12))
}

@Composable
private fun Metric(icon: ImageVector, value: String, label: String, m: Modifier) {
    Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(18.dp), tint = BDColors.Red)
        // цифры перелистываются снизу вверх, а не прыгают
        androidx.compose.animation.AnimatedContent(value, label = "metric",
            transitionSpec = {
                (androidx.compose.animation.slideInVertically { it / 2 } + androidx.compose.animation.fadeIn(tween(180)))
                    .togetherWith(androidx.compose.animation.slideOutVertically { -it / 2 } + androidx.compose.animation.fadeOut(tween(180)))
            }) { v -> Text(v, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp)) }
        Text(label, color = Soft, fontSize = 11.sp)
    }
}

/** Живой график загрузки за последнюю минуту: тонкая алая линия с мягкой заливкой по низу карточки. */
private fun DrawScope.speedLine(hist: List<Long>) {
    if (hist.size < 2) return
    val max = (hist.maxOrNull() ?: 0L).coerceAtLeast(50_000L).toFloat()
    val n = 60; val step = size.width / (n - 1)
    val top = size.height * 0.62f; val h = size.height - top - 2f  // график по низу — не мешает цифрам
    val start = n - hist.size
    val line = Path(); val fill = Path()
    hist.forEachIndexed { i, v ->
        val x = (start + i) * step; val y = top + h * (1f - v / max)
        if (i == 0) { line.moveTo(x, y); fill.moveTo(x, size.height); fill.lineTo(x, y) } else { line.lineTo(x, y); fill.lineTo(x, y) }
    }
    fill.lineTo(size.width, size.height); fill.close()
    drawPath(fill, Brush.verticalGradient(listOf(BDColors.Red.copy(alpha = 0.18f), Color.Transparent), top, size.height))
    drawPath(line, BDColors.Red.copy(alpha = 0.6f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
}

@Composable
private fun VLine() = Box(Modifier.width(1.dp).height(44.dp).background(Color(0x22FFFFFF)))

@Composable
private fun BigTile(title: String, sub: String, m: Modifier, onClick: () -> Unit, art: @Composable () -> Unit) {
    Column(m.demonPanel(22).clickable(onClick = onClick).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
            Icon(BDIcons.Chevron, null, Modifier.size(18.dp), tint = Soft)
        }
        Text(sub, color = Soft, fontSize = 11.sp, maxLines = 1)
        Row(Modifier.fillMaxWidth().height(46.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { art() }
            Icon(BDIcons.Arrow, null, Modifier.size(18.dp), tint = Color.White)
        }
    }
}

/**
 * Карта мира из точек: материки — тусклые точки, страны серверов — алые, выбранная — пульсирует.
 * Карта 48×20 (равнопромежуточная проекция), «#» — суша.
 */
private val WORLD = listOf(
    "................................................",
    "......#####..........###..########..............",
    "...##########.......####.##############.........",
    ".##############....###.##################.......",
    "..############.....##########################...",
    "...##########.....#########################.....",
    "....########......########################......",
    ".....######........######...############........",
    "......####.........#######....#####..###........",
    ".......###..........######.....###.....#........",
    "........####........#####.......#......##.......",
    "........######.......####...............###.....",
    "........#######......###...............######...",
    ".........#####.......##................#######..",
    "..........###........#..................####....",
    "..........##...................................",
    "...........#....................................",
    "................................................",
    "................................................",
    "................................................",
)

/** Примерные координаты стран (широта, долгота) по коду группы c-XX. */
private val GEO = mapOf(
    "CA" to (56f to -106f), "US" to (39f to -98f), "DE" to (51f to 10f), "PL" to (52f to 19f), "NL" to (52f to 5f),
    "FI" to (62f to 26f), "FR" to (46f to 2f), "GB" to (54f to -2f), "SE" to (60f to 15f), "TR" to (39f to 35f),
    "KZ" to (48f to 67f), "JP" to (36f to 138f), "SG" to (1f to 104f), "WL" to (56f to 38f),
)

@Composable
private fun WorldDots(s: UiState) {
    val t = rememberInfiniteTransition(label = "map")
    val p = t.animateFloat(0f, 1f, infiniteRepeatable(tween(1_600), RepeatMode.Restart), label = "ping").value
    Canvas(Modifier.size(width = 112.dp, height = 44.dp)) {
        val cols = 48; val rows = 20
        val cw = size.width / cols; val ch = size.height / rows
        WORLD.forEachIndexed { y, line -> line.forEachIndexed { x, c ->
            if (c == '#') drawCircle(Color(0x40FFFFFF), cw * 0.32f, Offset(x * cw + cw / 2, y * ch + ch / 2))
        } }
        fun pos(lat: Float, lon: Float) = Offset((lon + 180f) / 360f * size.width, (90f - lat) / 180f * size.height * 1.9f - size.height * 0.05f)
        s.groups.forEach { g ->
            val code = if (g == "wl") "WL" else g.removePrefix("c-").uppercase()
            val (lat, lon) = GEO[code] ?: return@forEach
            val o = pos(lat, lon)
            val sel = g == s.selected
            if (sel) drawCircle(BDColors.Red.copy(alpha = (1f - p) * 0.6f), cw * (1f + 3f * p), o)
            drawCircle(if (sel) BDColors.Neon else BDColors.Red, cw * (if (sel) 0.9f else 0.6f), o)
        }
    }
}

/** Маленький переключатель-иконка для плитки White list. */
@Composable
private fun WlSwitch(on: Boolean, enabled: Boolean) {
    val x by animateFloatAsState(if (on) 1f else 0f, tween(250), label = "wl")
    Box(Modifier.size(width = 46.dp, height = 26.dp).clip(RoundedCornerShape(13.dp))
        .background(if (on) BDColors.Red else if (enabled) Color(0xFF2A2629) else Color(0xFF1A1618))) {
        Box(Modifier.padding(start = (4 + 20 * x).dp, top = 4.dp).size(18.dp).clip(CircleShape)
            .background(if (on) Color.White else if (enabled) Soft else Color(0xFF4A4548)))
    }
}

@Composable
private fun DemonBar(onProtect: () -> Unit, onPlans: () -> Unit, onProfile: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).demonPanel(28).padding(4.dp)) {
        Tab(BDIcons.Home, "Главная", true) {}
        Tab(BDIcons.Shield, "Защита", false, onProtect)
        Tab(BDIcons.Crown, "Тарифы", false, onPlans)
        Tab(BDIcons.Demon, "Профиль", false, onProfile)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Tab(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(22.dp))
            .background(if (active) Brush.verticalGradient(listOf(Color(0x33FF2B4A), Color(0x0AFF2B4A))) else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)))
            .clickable(onClickLabel = label) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, Modifier.size(22.dp), tint = if (active) BDColors.Red else Color.White)
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (active) BDColors.Red else Soft, maxLines = 1)
        if (active) Box(Modifier.padding(top = 3.dp).size(width = 26.dp, height = 2.dp).clip(RoundedCornerShape(1.dp)).background(BDColors.Red))
    }
}

private fun clock(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%02d:%02d".format(t / 60, t % 60)
}

@Suppress("unused") private val versionTag = BuildConfig.VERSION_NAME
