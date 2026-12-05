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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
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

/**
 * Liquid Glass: полупрозрачное тёмное стекло поверх адского фона, блик сверху,
 * алое свечение по нижней кромке.
 */
private fun Modifier.demonPanel(r: Int = 24, hot: Boolean = false) = this
    .clip(RoundedCornerShape(r.dp))
    .background(Brush.verticalGradient(listOf(Color(0xB0160B0E), Color(0xC00A0607), Color(0xCC12070A))))
    .background(Brush.verticalGradient(0f to Color(0x24FFFFFF), 0.32f to Color.Transparent, 0.62f to Color.Transparent,
        1f to (if (hot) Color(0x55FF2B4A) else Color(0x33FF2B4A))))
    .border(1.dp, Brush.verticalGradient(listOf(Color(0x59FFFFFF), Color(0x26FF2B4A), if (hot) Color(0xCCFF2B4A) else Color(0x99FF2B4A))),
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

    val clock = rememberClock()
    Box(Modifier.fillMaxSize()) {
        val blur by animateFloatAsState(if (showCountries) 14f else 0f, tween(300), label = "blur")
        HellBackground(s.connected, clock)
        Column(Modifier.fillMaxSize().blur(blur.dp).padding(horizontal = 16.dp)) {
            // ── шапка: демон + BLACKDEMON / SHADOW NETWORK, Premium, уведомления, настройки
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val narrow = maxWidth < 340.dp
                Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) { drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = 0.45f), Color.Transparent))) }
                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(online.blackdemon.app.R.drawable.bd_demon3d), null, Modifier.size(40.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("BLACK", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color(0xFFE9E4E6), letterSpacing = (-0.3).sp)
                            Text("DEMON", fontSize = 18.sp, fontWeight = FontWeight.Black, color = BDColors.Red, letterSpacing = (-0.3).sp)
                        }
                        Text("SHADOW NETWORK", fontSize = 8.sp, color = Soft, letterSpacing = 3.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                    PremiumPill(narrow) { open(Screen.PLANS) }
                    Spacer(Modifier.width(6.dp))
                    Box {
                        RoundBtn(BDIcons.Bell, "Уведомления") { open(Screen.NOTICES) }
                        if (s.unread > 0) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(8.dp).clip(CircleShape).background(BDColors.Red))
                    }
                    Spacer(Modifier.width(6.dp))
                    RoundBtn(BDIcons.Gear, "Настройки") { open(Screen.PREFS) }
                }
            }
            s.update?.let { u -> Banner("Доступна версия ${u.versionName}", s.updateProgress?.let { "${(it * 100).toInt()}%" } ?: "Обновить") { vm.installUpdate() } }
            s.error?.let { Banner(it, "Диагностика") { vm.dismissError(); open(Screen.DIAG) } }

            // ── сервер с картой
            ServerCard(s, clock, openCountries)

            // ── 3D-ядро и кнопка питания
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                DemonCore(s.status, clock, Modifier.fillMaxSize().padding(bottom = 34.dp)) { vm.toggle() }
                PowerButton(s.status, clock, 88.dp) { vm.toggle() }
            }
            Text(
                when (s.status) { "connected" -> "Подключено"; "connecting" -> "Подключение…"; else -> "Отключено" },
                color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
            Text(
                when (s.status) {
                    "connected" -> "${s.netProfile.label} · " + if (s.mobileBoost) "настроено под сеть" else "нажмите, чтобы отключиться"
                    "connecting" -> s.activity.ifEmpty { "Подбираем лучший сервер" }
                    else -> "Нажмите для подключения"
                },
                color = Soft, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp),
            )

            // ── скорость и время
            val hist = s.downHistory
            Row(Modifier.fillMaxWidth().demonPanel(22).drawBehind { speedLine(hist, clock.value) }.padding(top = 10.dp, bottom = 22.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Metric(BDIcons.Down, "%.2f".format(s.speedDown * 8 / 1_000_000.0), "Мбит/с", Modifier.weight(1f))
                VLine()
                Metric(BDIcons.Up, "%.2f".format(s.speedUp * 8 / 1_000_000.0), "Мбит/с", Modifier.weight(1f))
                VLine()
                Metric(BDIcons.Timer, fmtClock(if (s.connected) now - (s.connectedAt ?: now) else 0L), "Время", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))

            // ── защита
            Row(
                Modifier.fillMaxWidth().demonPanel(20, hot = true).clickable { open(Screen.PROTECT) }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) { drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = 0.5f), Color.Transparent))) }
                    Icon(if (s.connected) BDIcons.ShieldOk else BDIcons.Shield, null, Modifier.size(30.dp), tint = BDColors.Red)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Ваша интернет-защита", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (s.connected) "Активна · трафик зашифрован" else "Подключение неактивно", color = if (s.connected) Ok else Soft, fontSize = 12.sp)
                        if (!s.connected) {
                            Spacer(Modifier.width(6.dp))
                            Canvas(Modifier.size(15.dp)) {
                                drawCircle(BDColors.Red)
                                val w = size.width
                                drawLine(Color.White, Offset(w / 2, w * 0.24f), Offset(w / 2, w * 0.56f), w * 0.13f, StrokeCap.Round)
                                drawCircle(Color.White, w * 0.075f, Offset(w / 2, w * 0.76f))
                            }
                        }
                    }
                }
                ArrowBtn()
            }
            Spacer(Modifier.height(10.dp))

            // ── две плитки
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().demonPanel(22).clickable(onClick = openCountries)) {
                    GlowMap(s, clock, Modifier.fillMaxWidth().height(54.dp))
                    Row(Modifier.padding(start = 12.dp, end = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Сменить страну", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text("Выбрать сервер", color = Soft, fontSize = 11.sp, maxLines = 1)
                        }
                        ArrowBtn()
                    }
                }
                val wlOn = s.wlForce
                Column(Modifier.weight(1f).fillMaxHeight().demonPanel(22, hot = wlOn).clickable {
                    if (wlOn) vm.setWhitelistForce(false) else if (s.wlAvailable) showWlRoute = true else vm.setWhitelistForce(true)
                }.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(BDIcons.Rocket, null, Modifier.size(30.dp), tint = BDColors.Red)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Белый список", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(when { s.wlForce -> if (s.wlRoute == "blocked") "Вкл · заблокир." else "Включено"; s.whitelistMode -> "Авто"
                                !s.wlAvailable -> "Сервер недоступен"; else -> "Готов" }, color = Soft, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.weight(1f).height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WlSwitch(wlOn, s.wlAvailable || wlOn)
                        Spacer(Modifier.weight(1f))
                        ArrowBtn()
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            DemonBar(onProtect = { open(Screen.PROTECT) }, onTraffic = { open(Screen.TRAFFIC) }, onProfile = { open(Screen.SETTINGS) })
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

@Composable
private fun RoundBtn(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(38.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color(0x10FF2B4A))))
        .border(1.dp, Brush.verticalGradient(listOf(Color(0x59FFFFFF), Color(0x99FF2B4A))), CircleShape).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(19.dp), tint = Color.White) }

@Composable
private fun Banner(text: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).demonPanel(16, hot = true).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(action, color = BDColors.Neon, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ServerCard(s: UiState, clock: androidx.compose.runtime.State<Float>, onClick: () -> Unit) {
    val g = s.selected
    Row(
        Modifier.fillMaxWidth().demonPanel(22).clickable(onClickLabel = "Выбрать сервер", onClick = onClick).padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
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
                    g.isNotEmpty() && g == s.best -> "Лучший сервер ⚡"
                    else -> "Автовыбор"
                },
                color = Soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        SignalBars(s.pings[g])
        Spacer(Modifier.width(6.dp))
        Text(s.pings[g]?.let { "$it ms" } ?: "— ms", color = Color.White, fontSize = 14.sp)
        GlowMap(s, clock, Modifier.padding(start = 6.dp).size(width = 92.dp, height = 46.dp), zoom = true, fadeLeft = true)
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

/** Живой график загрузки по низу карточки: огненная линия со свечением; без трафика — тихая волна. */
private fun DrawScope.speedLine(hist: List<Long>, t: Float) {
    val n = 60; val step = size.width / (n - 1)
    val top = size.height * 0.62f; val h = size.height - top - 3f
    val max = (hist.maxOrNull() ?: 0L).coerceAtLeast(50_000L).toFloat()
    val start = n - hist.size
    val line = Path(); val fill = Path()
    for (i in 0 until n) {
        val x = i * step
        val idle = 0.16f + 0.10f * kotlin.math.sin(i * 0.45f + t * 1.6f) + 0.07f * kotlin.math.sin(i * 0.17f - t * 0.9f) +
            0.05f * kotlin.math.sin(i * 1.3f + t * 2.3f)
        val v = if (i >= start && hist.isNotEmpty()) maxOf(hist[i - start] / max, idle * 0.5f) else idle
        val y = top + h * (1f - v.coerceIn(0f, 1f))
        if (i == 0) { line.moveTo(x, y); fill.moveTo(x, size.height); fill.lineTo(x, y) } else { line.lineTo(x, y); fill.lineTo(x, y) }
    }
    fill.lineTo(size.width, size.height); fill.close()
    drawPath(fill, Brush.verticalGradient(listOf(BDColors.Red.copy(alpha = 0.35f), Color.Transparent), top, size.height))
    drawPath(line, BDColors.Red.copy(alpha = 0.35f), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
    drawPath(line, Color(0xFFFF5468), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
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
private fun DemonBar(onProtect: () -> Unit, onTraffic: () -> Unit, onProfile: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).demonPanel(28).padding(4.dp)) {
        Tab(BDIcons.Home, "Главная", true) {}
        Tab(BDIcons.Shield, "Защита", false, onProtect)
        Tab(BDIcons.Chart, "Трафик", false, onTraffic)
        Tab(BDIcons.Demon, "Профиль", false, onProfile)
    }
}

/** Кнопка Premium с короной: ведёт к тарифам. На узком экране — только корона. */
@Composable
private fun PremiumPill(narrow: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(38.dp).clip(RoundedCornerShape(19.dp))
            .background(Brush.verticalGradient(listOf(Color(0x33FF2B4A), Color(0x14FF2B4A))))
            .border(1.dp, Brush.verticalGradient(listOf(Color(0x66FFFFFF), BDColors.Red)), RoundedCornerShape(19.dp))
            .clickable(onClickLabel = "Premium", onClick = onClick).padding(horizontal = if (narrow) 9.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(BDIcons.Crown, "Premium", Modifier.size(19.dp), tint = BDColors.Red)
        if (!narrow) { Spacer(Modifier.width(6.dp)); Text("Premium", color = BDColors.Red, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
    }
}

/** Круглая стеклянная кнопка-стрелка в карточках. */
@Composable
private fun ArrowBtn() = Box(
    Modifier.size(32.dp).clip(CircleShape).background(Color(0x1AFFFFFF)).border(1.dp, Color(0x33FFFFFF), CircleShape),
    contentAlignment = Alignment.Center,
) { Icon(BDIcons.Chevron, null, Modifier.size(18.dp), tint = Color.White) }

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

private fun fmtClock(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60)
}

@Suppress("unused") private val versionTag = BuildConfig.VERSION_NAME
