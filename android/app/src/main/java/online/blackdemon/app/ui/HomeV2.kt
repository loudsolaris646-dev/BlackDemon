package online.blackdemon.app.ui

import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.BuildConfig
import online.blackdemon.app.UiState
import online.blackdemon.app.core.BD
import online.blackdemon.app.core.groupFlag
import online.blackdemon.app.core.groupTitle

private val Card = Color(0xFF0E0B0D)
private val CardLine = Color(0x1FFFFFFF)
private val Muted = Color(0xFFA9A4AA)

/**
 * Главный экран 2.0 — чистый чёрный, всё важное на одном экране:
 * шапка → карточка страны со статусом → кольцо-кнопка → пинг → White list → «Сменить страну» / «Без VPN» → меню.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen2(s: UiState, vm: AppViewModel, open: (Screen) -> Unit) {
    var showCountries by remember { mutableStateOf(false) }
    var showWlRoute by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.connected) { while (s.connected) { now = System.currentTimeMillis(); delay(1000) } }
    val uri = LocalUriHandler.current
    val openCountries = { vm.measure(); vm.refreshNodes(); showCountries = true }

    Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 16.dp)) {
        // ── шапка
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(online.blackdemon.app.R.drawable.ic_logo), null, Modifier.size(34.dp))
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("BLACK", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = (-0.5).sp)
                    Text("DEMON.", fontSize = 19.sp, fontWeight = FontWeight.Black, color = BDColors.Red, letterSpacing = (-0.5).sp)
                    Text(" v${BuildConfig.VERSION_NAME}", fontSize = 11.sp, color = Muted, modifier = Modifier.padding(bottom = 4.dp))
                }
                Text("SHADOW NETWORK", fontSize = 9.sp, color = BDColors.Red.copy(alpha = 0.85f), letterSpacing = 2.5.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(Modifier.size(38.dp).clip(CircleShape).background(Card).clickable(onClickLabel = "Настройки") { open(Screen.PREFS) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Settings, "Настройки", Modifier.size(20.dp), tint = Color.White)
            }
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(38.dp).clip(CircleShape).background(Card).clickable(onClickLabel = "Уведомления") { open(Screen.NOTICES) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.NotificationsNone, "Уведомления", Modifier.size(21.dp), tint = Color.White)
                if (s.unread > 0) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(8.dp).clip(CircleShape).background(BDColors.Red))
            }
        }
        s.update?.let { u -> UpdateStrip(u.versionName, s.updateProgress) { vm.installUpdate() } }
        s.error?.let { ErrorStrip("$it  ·  Нажмите — диагностика") { vm.dismissError(); open(Screen.DIAG) } }

        // ── карточка страны + статус
        CountryCard(s, openCountries)

        // ── кольцо-кнопка
        RingButton(s.status, { vm.toggle() }, Modifier.weight(1f).fillMaxWidth())
        Text(
            when (s.status) {
                "connected" -> "Защищено · ${elapsed2(now - (s.connectedAt ?: now))}"
                "connecting" -> "Ищем лучший сервер и подключаемся…"
                else -> "Нажмите на кнопку, мы готовы подключаться"
            },
            color = if (s.connected) Color.White else Color(0xFFCFCACD), fontSize = 14.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        )

        // ── пинг
        val ping = s.pings[s.selected]
        Row(
            Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(50)).background(Card)
                .border(1.dp, CardLine, RoundedCornerShape(50)).clickable { vm.measure() }
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Speed, null, Modifier.size(15.dp), tint = pingTint(ping))
            Spacer(Modifier.width(8.dp))
            Text(ping?.let { "$it ms" } ?: "— ms", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))

        // ── White list
        // White list: переключатель + шестерёнка (ссылка своего моста). Показываем всегда.
        run {
            val wlOn = s.wlForce || s.whitelistMode
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Card).border(1.dp, CardLine, RoundedCornerShape(30.dp))
                    .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Shield, null, Modifier.size(20.dp), tint = if (wlOn) BDColors.Red else Muted)
                Spacer(Modifier.width(10.dp))
                Text("White list", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        s.wlForce -> if (s.wlRoute == "blocked") "Активно · заблокированное" else "Активно · весь трафик"
                        s.whitelistMode -> "Авто"
                        !s.wlAvailable -> "Нет адресов"
                        else -> "Не активно"
                    },
                    color = if (wlOn) BDColors.Neon else Muted, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1,
                )
                Switch(
                    checked = s.wlForce,
                    enabled = s.wlAvailable || s.wlForce,
                    onCheckedChange = { on -> if (on) showWlRoute = true else vm.setWhitelistForce(false) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White, checkedTrackColor = BDColors.Red, checkedBorderColor = Color.Transparent,
                        uncheckedThumbColor = Color(0xFF8E8A90), uncheckedTrackColor = Color(0xFF2A2629), uncheckedBorderColor = Color.Transparent,
                        disabledUncheckedThumbColor = Color(0xFF4A4548), disabledUncheckedTrackColor = Color(0xFF1A1618),
                        disabledUncheckedBorderColor = Color.Transparent,
                    ),
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        // ── две карточки
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "Сменить страну", Icons.Outlined.SwapHoriz, onClick = openCountries,
                status = if (s.pinned) "Выбрано вручную" else "Авто · лучший пинг", statusColor = Muted) {
                s.groups.filter { it != "wl" }.take(3).forEach { g -> FlagDot(groupFlag(g)) { vm.chooseCountry(g) } }
                if (s.groups.size > 3) MoreDot(openCountries)
            }
            val bypass = s.routing.bypassApps
            Tile(Modifier.weight(1f), "Без VPN", Icons.Outlined.Apps, onClick = { open(Screen.APPS) },
                status = if (bypass.isEmpty()) "Все через VPN" else "Активно · ${bypass.size}",
                statusColor = if (bypass.isEmpty()) Muted else Color(0xFF3DDC84)) {
                bypass.take(3).forEach { AppDot(it) }
                MoreDot { open(Screen.APPS) }
            }
        }
        Spacer(Modifier.height(10.dp))

        // ── меню
        BottomBar2(
            onHome = {},
            onPlans = { open(Screen.PLANS) },
            onSupport = { open(Screen.PROTECT) },
            onProfile = { open(Screen.SETTINGS) },
        )
    }

    if (showWlRoute) WlRouteDialog(s.wlRoute, onPick = { r -> showWlRoute = false; vm.setWhitelistForce(true, r) },
        onApps = { showWlRoute = false; open(Screen.APPS) }, onClose = { showWlRoute = false })

    if (showCountries) {
        ModalBottomSheet(
            onDismissRequest = { showCountries = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
            containerColor = BDColors.Sheet,
        ) { Compact { CountriesSheet(s, vm) { showCountries = false } } }
    }
}

@Composable
private fun CountryCard(s: UiState, onClick: () -> Unit) {
    val g = s.selected
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF15090D), Card)))
            .border(1.dp, CardLine, RoundedCornerShape(26.dp))
            .clickable(onClickLabel = "Сменить страну", onClick = onClick).padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // флаг «объёмный»: стеклянный круг с бликом и плавная смена страны
            androidx.compose.animation.AnimatedContent(g, label = "flag",
                transitionSpec = { (androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.7f))
                    .togetherWith(androidx.compose.animation.fadeOut() + androidx.compose.animation.scaleOut(targetScale = 1.2f)) }) { gg ->
                Box(
                    Modifier.size(50.dp).clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFF2A2326), Color(0xFF121013))))
                        .border(1.dp, Color(0x33FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (gg.isEmpty()) "🌐" else groupFlag(gg), fontSize = 28.sp)
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color.Transparent, Color.Transparent))))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                androidx.compose.animation.AnimatedContent(g, label = "name") { gg ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (gg.isEmpty()) "Авто" else groupTitle(gg), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(20.dp), tint = Muted)
                        if (gg.isNotEmpty() && gg == s.best) Text("★", color = BDColors.Neon, fontSize = 13.sp,
                            modifier = Modifier.clip(CircleShape).background(BDColors.Red.copy(alpha = 0.15f)).padding(horizontal = 6.dp, vertical = 1.dp))
                    }
                }
                // пинг · онлайн · рекомендуем
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val p = s.pings[g]
                    Text(p?.let { "$it мс" } ?: "— мс", color = pingTint(p), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    s.nodeStats[if (g == "wl") "WL" else g.removePrefix("c-")]?.let {
                        Text("  ·  ${it.online} онлайн", color = Muted, fontSize = 12.sp)
                    }
                    if (g.isNotEmpty() && g == s.best) Text("  ·  лучший", color = BDColors.Neon, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            val (txt, c) = when (s.status) {
                "connected" -> "Защищено" to Color(0xFF3DDC84)
                "connecting" -> "Подключение" to BDColors.Yellow
                else -> "Отключено" to Muted
            }
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.12f)).border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(c))
                Spacer(Modifier.width(5.dp))
                Text(txt, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        // что происходит — отдельной строкой, без обрезки
        Row(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x0DFFFFFF))
            .padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val dot = when (s.status) { "connected" -> Color(0xFF3DDC84); "connecting" -> BDColors.Yellow; else -> Muted }
            Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(7.dp))
            androidx.compose.animation.AnimatedContent(
                s.activity.ifEmpty { if (s.pinned) "Выбрано вручную" else "Автовыбор сервера" }, label = "activity",
            ) { a -> Text(a, color = Color(0xFFD9D4D8), fontSize = 12.sp, maxLines = 2) }
        }
    }
}

/**
 * Кольцо-кнопка: тонкое серое кольцо; при подключении по нему бегает алая дуга,
 * при защите кольцо заливается алым, расходится ударная волна и мерцают сегменты щита.
 */
@Composable
private fun RingButton(status: String, onClick: () -> Unit, modifier: Modifier) {
    val on = status == "connected"
    val busy = status == "connecting"
    // бесконечные анимации идут только в нужном состоянии: в покое кольцо не перерисовывается (экономия батареи)
    var spin = 0f; var breathe = 0f; var scan = 0f
    if (busy) {
        val t = rememberInfiniteTransition(label = "busy")
        spin = t.animateFloat(0f, 360f, infiniteRepeatable(tween(1_200, easing = LinearEasing)), label = "spin").value
    }
    if (on) {
        val t = rememberInfiniteTransition(label = "on")
        breathe = t.animateFloat(0f, 1f, infiniteRepeatable(tween(2_400, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "breathe").value
        scan = t.animateFloat(0f, 360f, infiniteRepeatable(tween(6_000, easing = LinearEasing)), label = "scan").value
    }
    val fill by animateFloatAsState(if (on) 1f else 0f, tween(700), label = "fill")
    val haptic = LocalHapticFeedback.current
    val wave = remember { Animatable(1f) }
    LaunchedEffect(on) {
        if (on) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); wave.snapTo(0f); wave.animateTo(1f, tween(1_300, easing = LinearOutSlowInEasing)) }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * 0.64f
        Canvas(Modifier.size(side)) {
            val c = center
            val r = size.minDimension / 2f * 0.86f
            val box = Size(r * 2, r * 2); val tl = Offset(c.x - r, c.y - r)
            // свечение при защите
            if (fill > 0.01f) drawCircle(
                Brush.radialGradient(listOf(BDColors.Red.copy(alpha = (0.22f + 0.08f * breathe) * fill), Color.Transparent), c, r * 1.25f), r * 1.25f, c,
            )
            // Demon Core: объёмная стеклянная сфера — тёмное ядро, внутреннее алое свечение, блик сверху, тень снизу
            val core = r * 0.9f
            drawCircle(Brush.radialGradient(listOf(Color(0xFF1E0B12), Color(0xFF0A0507), Color.Black), Offset(c.x, c.y + core * 0.15f), core * 1.05f), core, c)
            val inner = if (on) 0.30f + 0.10f * breathe else if (busy) 0.18f else 0.08f
            drawCircle(Brush.radialGradient(listOf(BDColors.Red.copy(alpha = inner), Color.Transparent), Offset(c.x, c.y + core * 0.35f), core * 0.9f), core, c)
            // блик стекла
            drawOval(Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x00FFFFFF)), c.y - core * 0.92f, c.y - core * 0.45f),
                Offset(c.x - core * 0.5f, c.y - core * 0.92f), Size(core * 1.0f, core * 0.5f))
            // стеклянная кромка
            drawCircle(Brush.sweepGradient(listOf(Color(0x55FFFFFF), Color(0x10FFFFFF), Color(0x30FF5470), Color(0x10FFFFFF), Color(0x55FFFFFF)), c),
                core, c, style = Stroke(1.2.dp.toPx()))
            // демонический глаз над значком питания
            val ey = c.y - core * 0.42f; val ew = core * 0.26f
            val eye = androidx.compose.ui.graphics.Path().apply {
                moveTo(c.x - ew, ey); quadraticTo(c.x, ey - ew * 0.55f, c.x + ew, ey); quadraticTo(c.x, ey + ew * 0.55f, c.x - ew, ey); close()
            }
            val eyeCol = if (on) BDColors.Neon else if (busy) BDColors.Red else Color(0xFF6E2A38)
            drawPath(eye, eyeCol.copy(alpha = if (on) 0.95f else 0.75f))
            drawOval(Color.Black, Offset(c.x - ew * 0.12f, ey - ew * 0.28f), Size(ew * 0.24f, ew * 0.56f))
            // базовое кольцо
            drawCircle(Color(0xFF2E2A30), r, c, style = Stroke(5.dp.toPx()))
            // защита: алое кольцо
            if (fill > 0.01f) drawArc(
                Brush.sweepGradient(listOf(BDColors.GoldDeep, BDColors.Red, BDColors.Neon, BDColors.Red, BDColors.GoldDeep), c),
                -90f, 360f * fill, false, tl, box, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round),
            )
            // подключение: бегущая дуга
            if (busy) drawArc(
                Brush.sweepGradient(listOf(Color.Transparent, BDColors.Red, BDColors.Neon), c),
                spin, 110f, false, tl, box, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round),
            )
            // щит: сегменты по внешнему контуру, по ним бежит луч
            if (fill > 0.01f) {
                val rr = r * 1.12f
                for (i in 0 until 24) {
                    val start = i * 15f - 90f + 2f
                    var d = (((start + 5.5f + 90f) - scan) % 360f + 360f) % 360f
                    if (d > 180f) d = 360f - d
                    val lit = (1f - d / 60f).coerceIn(0f, 1f)
                    drawArc(BDColors.Red.copy(alpha = fill * (0.10f + 0.6f * lit)), start, 11f, false,
                        Offset(c.x - rr, c.y - rr), Size(rr * 2, rr * 2), style = Stroke((1.5f + 1.5f * lit).dp.toPx()))
                }
            }
            // ударная волна
            if (wave.value < 1f) {
                val w = wave.value
                drawCircle(BDColors.Red.copy(alpha = (1f - w) * 0.7f), r * (1f + 0.45f * w), c, style = Stroke((5f * (1f - w) + 1f).dp.toPx()))
            }
            // значок питания (чуть ниже центра — над ним глаз)
            val pc = Offset(c.x, c.y + r * 0.08f)
            val pr = r * 0.2f
            val col = if (on) Color.White else Color(0xFFE6E2E5)
            drawArc(col, -55f, 290f, false, Offset(pc.x - pr, pc.y - pr), Size(pr * 2, pr * 2), style = Stroke(r * 0.045f, cap = StrokeCap.Round))
            drawLine(col, Offset(pc.x, pc.y - pr * 1.3f), Offset(pc.x, pc.y - pr * 0.15f), r * 0.045f, StrokeCap.Round)
        }
        Box(
            Modifier.size(side * 0.8f).clip(CircleShape)
                .clickable(onClickLabel = if (on) "Отключить" else "Подключить") { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        )
    }
}

@Composable
private fun Tile(
    m: Modifier, title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit,
    status: String, statusColor: Color, dots: @Composable () -> Unit,
) {
    Column(
        m.clip(RoundedCornerShape(26.dp)).background(Card).border(1.dp, CardLine, RoundedCornerShape(26.dp))
            .clickable(onClick = onClick).padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f))
            Box(Modifier.size(30.dp).clip(CircleShape).background(Color(0xFF1A1618)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(16.dp), tint = Color.White)
            }
        }
        Text(status, color = statusColor, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { dots() }
    }
}

@Composable
private fun FlagDot(flag: String, onClick: () -> Unit) =
    Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF1A1618)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(flag, fontSize = 18.sp)
    }

@Composable
private fun MoreDot(onClick: () -> Unit) =
    Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF1A1618)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text("···", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }

/** Иконка приложения, которое идёт мимо VPN. */
@Composable
private fun AppDot(pkg: String) {
    val ctx = LocalContext.current
    val bmp = remember(pkg) {
        runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(64, 64).asImageBitmap() }.getOrNull()
    }
    Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF1A1618)), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp, null, Modifier.size(22.dp).clip(CircleShape))
    }
}

@Composable
private fun BottomBar2(onHome: () -> Unit, onPlans: () -> Unit, onSupport: () -> Unit, onProfile: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(30.dp)).background(Card)
            .border(1.dp, CardLine, RoundedCornerShape(30.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BarItem(Icons.Outlined.Home, "Главная", true, onHome)
        BarItem(Icons.Outlined.Shield, "Защита", false, onSupport)
        BarItem(Icons.Outlined.WorkspacePremium, "Тарифы", false, onPlans)
        BarItem(Icons.Outlined.Person, "Профиль", false, onProfile)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BarItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean, onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(24.dp))
            .background(if (active) Color(0xFF1C1719) else Color.Transparent)
            .clickable(onClickLabel = label) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, Modifier.size(20.dp), tint = if (active) BDColors.Red else Muted)
        Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = if (active) Color.White else Muted, maxLines = 1)
    }
}

@Composable
private fun UpdateStrip(version: String, progress: Float?, onUpdate: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(20.dp)).background(BDColors.Red.copy(alpha = 0.14f))
            .border(1.dp, BDColors.Red.copy(alpha = 0.4f), RoundedCornerShape(20.dp)).clickable(enabled = progress == null, onClick = onUpdate)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Доступна версия $version", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(progress?.let { "${(it * 100).toInt()}%" } ?: "Обновить", color = BDColors.Neon, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ErrorStrip(text: String, onClose: () -> Unit) {
    Text(
        text, color = Color.White, fontSize = 12.5.sp,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x33FF2B4A))
            .clickable(onClick = onClose).padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

private fun pingTint(p: Int?): Color = when {
    p == null -> Muted
    p < 120 -> Color(0xFF3DDC84)
    p < 250 -> Color(0xFFFFC14D)
    else -> BDColors.Red
}

private fun elapsed2(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60)
}


/** Включение White list: какой трафик пускать через мост. */
@Composable
private fun WlRouteDialog(current: String, onPick: (String) -> Unit, onApps: () -> Unit, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(BDColors.Sheet).border(1.dp, CardLine, RoundedCornerShape(24.dp)).padding(16.dp)) {
            Text("White list", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Работает, когда оператор пускает только сайты из белого списка. Что пускать через мост?",
                color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            WlOption("Весь трафик", "Всё, кроме российских сайтов — через мост", current == "all") { onPick("all") }
            WlOption("Только заблокированное", "Мессенджеры, соцсети и закрытые сайты; остальное напрямую — экономит трафик", current == "blocked") { onPick("blocked") }
            WlOption("Выбрать приложения", "Какие приложения идут мимо VPN", false, onApps)
        }
    }
}

@Composable
private fun WlOption(title: String, sub: String, sel: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(16.dp))
            .background(if (sel) BDColors.Red.copy(alpha = 0.12f) else Card)
            .border(1.dp, if (sel) BDColors.Red else CardLine, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = Muted, fontSize = 11.sp)
        }
    }
}
