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
import androidx.compose.ui.res.imageResource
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


// ── минималистичная палитра бренда: чёрный, графит, тонкие кромки, алый — только акцент
private val Surface = Color(0xFF111013)
private val Surface2 = Color(0xFF18161A)
private val Hair = Color(0x14FFFFFF)
private val Soft = Color(0xFF8E8A91)
private val Ok = Color(0xFF3DDC84)
private val RedTint = Color(0x1FFF2B4A)

/** Плоская карточка с тонкой кромкой; активная — с алой кромкой. */
private fun Modifier.card(r: Int = 20, active: Boolean = false) = this
    .clip(RoundedCornerShape(r.dp))
    .background(Surface)
    .border(1.dp, if (active) BDColors.Red.copy(alpha = 0.55f) else Hair, RoundedCornerShape(r.dp))

/**
 * Главный экран (минимализм): шапка, сервер, ядро с кнопкой, скорость, три быстрых действия, меню.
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

    Box(Modifier.fillMaxSize().background(Color(0xFF070607))) {
        val blur by animateFloatAsState(if (showCountries) 14f else 0f, tween(300), label = "blur")
        Column(Modifier.fillMaxSize().blur(blur.dp).padding(horizontal = 16.dp)) {
            // ── шапка
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(online.blackdemon.app.R.drawable.bd_demon3d), null, Modifier.size(30.dp))
                Spacer(Modifier.width(8.dp))
                Text("Black", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = (-0.4).sp)
                Text("Demon", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = BDColors.Red, letterSpacing = (-0.4).sp)
                Spacer(Modifier.weight(1f))
                IconBtn(BDIcons.Crown, "Premium", tint = BDColors.Red) { open(Screen.PLANS) }
                Spacer(Modifier.width(8.dp))
                Box {
                    IconBtn(BDIcons.Bell, "Уведомления") { open(Screen.NOTICES) }
                    if (s.unread > 0) Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(7.dp).clip(CircleShape).background(BDColors.Red))
                }
            }
            s.update?.let { u -> Banner("Доступна версия ${u.versionName}", s.updateProgress?.let { "${(it * 100).toInt()}%" } ?: "Обновить") { vm.installUpdate() } }
            s.error?.let { Banner(it, "Диагностика") { vm.dismissError(); open(Screen.DIAG) } }

            // ── сервер
            ServerCard(s, openCountries)

            // ── ядро и кнопка
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CoreRing(s.status, clock) { vm.toggle() }
            }
            StatusLine(s)
            Spacer(Modifier.height(14.dp))

            // ── скорость и время (нажатие — подробная статистика)
            Row(Modifier.fillMaxWidth().card(18).clickable { open(Screen.TRAFFIC) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Metric(BDIcons.Down, "%.1f".format(s.speedDown * 8 / 1_000_000.0), "Мбит/с", Modifier.weight(1f))
                VLine()
                Metric(BDIcons.Up, "%.1f".format(s.speedUp * 8 / 1_000_000.0), "Мбит/с", Modifier.weight(1f))
                VLine()
                Metric(BDIcons.Timer, fmtClock(if (s.connected) now - (s.connectedAt ?: now) else 0L), "в сети", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))

            // ── быстрые действия
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile(BDIcons.Globe, "Страна", if (s.selected.isEmpty()) "Авто" else groupTitle(s.selected), Modifier.weight(1f),
                    onClick = openCountries)
                val wlOn = s.wlForce
                QuickTile(BDIcons.Rocket, "Белый список",
                    when { s.wlForce -> "Включён"; s.whitelistMode -> "Авто"; !s.wlAvailable -> "Недоступен"; else -> "Выключен" },
                    Modifier.weight(1f), active = wlOn,
                    trailing = { MiniSwitch(wlOn, s.wlAvailable || wlOn) }) {
                    if (wlOn) vm.setWhitelistForce(false) else if (s.wlAvailable) showWlRoute = true else vm.setWhitelistForce(true)
                }
                QuickTile(BDIcons.Grid, "Без VPN",
                    if (s.routing.bypassApps.isEmpty()) "Все через VPN" else "${s.routing.bypassApps.size} прилож.",
                    Modifier.weight(1f), badge = s.routing.bypassApps.size.takeIf { it > 0 }?.toString()) { open(Screen.APPS) }
            }
            Spacer(Modifier.height(12.dp))
            BottomBar(onProtect = { open(Screen.PROTECT) }, onProfile = { open(Screen.SETTINGS) }, onPrefs = { open(Screen.PREFS) })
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
private fun IconBtn(icon: ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) =
    Box(Modifier.size(40.dp).clip(CircleShape).background(Surface).border(1.dp, Hair, CircleShape)
        .clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(19.dp), tint = tint)
    }

@Composable
private fun Banner(text: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).card(16).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(BDColors.Red))
        Spacer(Modifier.width(10.dp))
        Text(text, color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(action, color = BDColors.Red, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ServerCard(s: UiState, onClick: () -> Unit) {
    val g = s.selected
    Row(
        Modifier.fillMaxWidth().card(20).clickable(onClickLabel = "Выбрать сервер", onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.animation.AnimatedContent(g, label = "flag") { gg ->
            Box(Modifier.size(42.dp).clip(CircleShape).background(Surface2), contentAlignment = Alignment.Center) {
                Text(if (gg.isEmpty()) "🌐" else groupFlag(gg), fontSize = 22.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (g.isEmpty()) "Авто" else groupTitle(g), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        Row(Modifier.clip(RoundedCornerShape(50)).background(Surface2).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            SignalBars(s.pings[g])
            Spacer(Modifier.width(6.dp))
            Text(s.pings[g]?.let { "$it мс" } ?: "— мс", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.width(4.dp))
        Icon(BDIcons.Chevron, null, Modifier.size(18.dp), tint = Soft)
    }
}

/**
 * Ядро: тонкие кольца-шкалы, в центре демон. Отключено — приглушено; подключение — бежит алая дуга;
 * защищено — сплошное алое кольцо и мягкое свечение. Нажатие — подключить / отключить.
 */
@Composable
private fun CoreRing(status: String, clock: androidx.compose.runtime.State<Float>, onClick: () -> Unit) {
    val on = status == "connected"; val busy = status == "connecting"
    val heat by animateFloatAsState(if (on) 1f else if (busy) 0.6f else 0f, tween(700), label = "heat")
    val haptic = LocalHapticFeedback.current
    val demon = androidx.compose.ui.graphics.ImageBitmap.imageResource(online.blackdemon.app.R.drawable.bd_demon3d)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val d = minOf(maxWidth, maxHeight, 300.dp)
        Box(Modifier.size(d).clip(CircleShape).clickable(onClickLabel = if (on) "Отключить" else "Подключить") {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick()
        }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val t = clock.value
                val c = center; val r = size.minDimension / 2 - 6.dp.toPx()
                // свечение
                val breath = 0.85f + 0.15f * kotlin.math.sin(t * 1.4f)
                drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = 0.22f * heat * breath), Color.Transparent), c, r * 1.05f), r * 1.05f, c)
                // шкала: 72 риски по внешнему кольцу
                for (i in 0 until 72) {
                    val a = Math.toRadians(i * 5.0).toFloat()
                    val long = i % 6 == 0
                    val r1 = r - (if (long) 9.dp else 5.dp).toPx()
                    drawLine(Color.White.copy(alpha = if (long) 0.16f else 0.07f),
                        Offset(c.x + r1 * kotlin.math.cos(a), c.y + r1 * kotlin.math.sin(a)),
                        Offset(c.x + r * kotlin.math.cos(a), c.y + r * kotlin.math.sin(a)), 1.dp.toPx())
                }
                val r2 = r * 0.80f
                drawCircle(Color.White.copy(alpha = 0.07f), r2, c, style = Stroke(1.dp.toPx()))
                drawCircle(Surface, r * 0.66f, c)
                drawCircle(Color.White.copy(alpha = 0.06f), r * 0.66f, c, style = Stroke(1.dp.toPx()))
                val tl = Offset(c.x - r2, c.y - r2); val sz = Size(r2 * 2, r2 * 2)
                if (busy) {
                    drawArc(Brush.sweepGradient(listOf(Color.Transparent, BDColors.Red), c), (t * 240f) % 360f, 110f, false, tl, sz,
                        style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                } else if (heat > 0.01f) {
                    drawCircle(BDColors.Red.copy(alpha = 0.18f * heat), r2, c, style = Stroke(9.dp.toPx()))
                    drawCircle(BDColors.Red.copy(alpha = heat), r2, c, style = Stroke(2.5.dp.toPx()))
                }
                // демон
                val k = r * 1.08f / demon.width
                val w = demon.width * k; val h = demon.height * k
                drawImage(demon, dstOffset = androidx.compose.ui.unit.IntOffset((c.x - w / 2).toInt(), (c.y - h / 2).toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()), alpha = 0.45f + 0.55f * maxOf(heat, if (busy) 0.6f else 0f))
            }
        }
    }
}

@Composable
private fun StatusLine(s: UiState) {
    val (title, color) = when (s.status) {
        "connected" -> "Защищено" to Ok
        "connecting" -> "Подключение…" to BDColors.Red
        else -> "Не защищено" to Soft
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(8.dp))
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            when (s.status) {
                "connected" -> "${s.netProfile.label} · нажмите на ядро, чтобы отключиться"
                "connecting" -> s.activity.ifEmpty { "Подбираем лучший сервер" }
                else -> "Нажмите на ядро, чтобы подключиться"
            },
            color = Soft, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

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

@Composable
private fun Metric(icon: ImageVector, value: String, label: String, m: Modifier) {
    Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
        // цифры перелистываются снизу вверх, а не прыгают
        androidx.compose.animation.AnimatedContent(value, label = "metric",
            transitionSpec = {
                (androidx.compose.animation.slideInVertically { it / 2 } + androidx.compose.animation.fadeIn(tween(180)))
                    .togetherWith(androidx.compose.animation.slideOutVertically { -it / 2 } + androidx.compose.animation.fadeOut(tween(180)))
            }) { v -> Text(v, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            Icon(icon, null, Modifier.size(12.dp), tint = BDColors.Red)
            Spacer(Modifier.width(3.dp))
            Text(label, color = Soft, fontSize = 11.sp)
        }
    }
}

@Composable
private fun VLine() = Box(Modifier.width(1.dp).height(30.dp).background(Hair))

/** Маленький переключатель внутри плитки. */
@Composable
private fun MiniSwitch(on: Boolean, enabled: Boolean) {
    val x by animateFloatAsState(if (on) 1f else 0f, tween(220), label = "sw")
    Box(Modifier.size(width = 32.dp, height = 19.dp).clip(RoundedCornerShape(10.dp))
        .background(if (on) BDColors.Red else Surface2).border(1.dp, if (on) Color.Transparent else Hair, RoundedCornerShape(10.dp))) {
        Box(Modifier.padding(start = (3 + 13 * x).dp, top = 3.dp).size(13.dp).clip(CircleShape)
            .background(if (on) Color.White else if (enabled) Soft else Color(0xFF3A363C)))
    }
}

/** Плитка быстрого действия: значок в алом чипе, название, состояние. */
@Composable
private fun QuickTile(
    icon: ImageVector, title: String, value: String, m: Modifier, active: Boolean = false, badge: String? = null,
    trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Column(
        m.fillMaxHeight().card(20, active)
            .clickable(onClickLabel = title) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(if (active) BDColors.Red else RedTint),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(18.dp), tint = if (active) Color.White else BDColors.Red)
            }
            Spacer(Modifier.weight(1f))
            when {
                trailing != null -> trailing()
                badge != null -> Text(badge, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Surface2).padding(horizontal = 7.dp, vertical = 2.dp))
                else -> Icon(BDIcons.Chevron, null, Modifier.size(16.dp), tint = Soft)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = if (active) BDColors.Red else Soft, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Нижнее меню: плавающая капсула, активный раздел — алая пилюля с подписью. */
@Composable
private fun BottomBar(onProtect: () -> Unit, onProfile: () -> Unit, onPrefs: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).card(26).padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Tab(BDIcons.Home, "Главная", true) {}
        Tab(BDIcons.Shield, "Защита", false, onProtect)
        Tab(BDIcons.Demon, "Профиль", false, onProfile)
        Tab(BDIcons.Gear, "Настройки", false, onPrefs)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Tab(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.weight(if (active) 1.5f else 1f).height(44.dp).clip(RoundedCornerShape(22.dp))
            .background(if (active) RedTint else Color.Transparent)
            .clickable(onClickLabel = label) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, Modifier.size(20.dp), tint = if (active) BDColors.Red else Soft)
        if (active) {
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = BDColors.Red, maxLines = 1)
        }
    }
}

private fun fmtClock(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60)
}
