package online.layersync.blackdemon.ui

import android.net.TrafficStats
import android.os.Process
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import online.layersync.blackdemon.MainViewModel
import online.layersync.blackdemon.R
import online.layersync.blackdemon.data.Config
import online.layersync.blackdemon.data.PLANS
import online.layersync.blackdemon.data.daysLeft
import online.layersync.blackdemon.data.roman
import online.layersync.blackdemon.vpn.Status
import online.layersync.blackdemon.vpn.VpnState

enum class Screen { MAIN, SERVERS, PLANS, BYPASS, PROFILE }

@Composable
fun BlackDemonApp(vm: MainViewModel, onToggle: () -> Unit, onBot: () -> Unit) {
    var screen by rememberSaveable { mutableStateOf(Screen.MAIN) }
    BackHandler(enabled = screen != Screen.MAIN) { screen = Screen.MAIN }
    val back = { screen = Screen.MAIN }
    // Жар фона «переезжает» в зависимости от экрана
    val glow = when (screen) {
        Screen.MAIN -> Offset(.5f, .46f); Screen.SERVERS, Screen.PROFILE -> Offset(.5f, 0f)
        Screen.PLANS -> Offset(.5f, 1f); Screen.BYPASS -> Offset(1f, 0f)
    }
    Box(Modifier.fillMaxSize().background(BD.bg).drawBehind {
        drawRect(Brush.radialGradient(
            0f to BD.glowWarm, .45f to BD.glowMid, 1f to BD.bg,
            center = Offset(size.width * glow.x, size.height * glow.y),
            radius = size.maxDimension * .62f))
    }) {
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            when (screen) {
                Screen.MAIN -> MainScreen(vm, onToggle) { screen = it }
                Screen.SERVERS -> ServersScreen(vm, back)
                Screen.PLANS -> PlansScreen(back, onBot)
                Screen.BYPASS -> BypassScreen(vm, back)
                Screen.PROFILE -> ProfileScreen(vm, back, onBot)
            }
        }
    }
}

/* ───────────── общие кусочки ───────────── */

@Composable
private fun RoundIconButton(icon: Int, label: String, size: Int = 44, onClick: () -> Unit) =
    Box(Modifier.size(size.dp).glass(CircleShape).clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        Alignment.Center) {
        Icon(painterResource(icon), label, Modifier.size(20.dp), tint = BD.text)
    }

@Composable
private fun Header(title: String, back: () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(R.drawable.ic_back, "Назад", onClick = back)
        Spacer(Modifier.width(12.dp))
        Text(title, color = BD.text, fontSize = 22.sp, fontWeight = FontWeight.Black)
    }

@Composable
private fun Caps(t: String, color: Color = BD.muted) =
    Text(t.uppercase(), color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.3.sp)

@Composable
private fun Lead(t: String) =
    Text(t, color = BD.soft, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 14.dp))

private fun pingColor(ms: Int?) = when {
    ms == null -> BD.muted
    ms < 80 -> BD.good
    ms < 200 -> BD.gold
    else -> BD.ember
}

@Composable
private fun CircleNum(text: String, hot: Boolean = false, size: Int = 40) =
    Box(Modifier.size(size.dp).clip(CircleShape)
        .then(if (hot) Modifier.background(BD.ember) else Modifier.border(1.dp, Color.White.copy(alpha = .16f), CircleShape)),
        Alignment.Center) {
        Text(text, color = if (hot) Color.White else BD.emberSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }

/* ───────────── главный ───────────── */

@Composable
private fun MainScreen(vm: MainViewModel, onToggle: () -> Unit, go: (Screen) -> Unit) {
    val status by VpnState.status.collectAsState()
    val since by VpnState.since.collectAsState()
    val servers by vm.servers.collectAsState()
    val sel by vm.selected.collectAsState()
    val lat by vm.latency.collectAsState()
    val msg by vm.message.collectAsState()
    val info by vm.userInfo.collectAsState()
    val cur = servers.getOrNull(sel)

    // Скорость загрузки: трафик ядра Xray (оно в нашем процессе) за секунду
    var speed by remember { mutableStateOf<Double?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(status) {
        speed = null
        if (status != Status.ON) return@LaunchedEffect
        val uid = Process.myUid()
        var last = TrafficStats.getUidRxBytes(uid)
        while (true) {
            delay(1000)
            val rx = TrafficStats.getUidRxBytes(uid)
            if (last >= 0 && rx >= last) speed = (rx - last) * 8 / 1_000_000.0
            last = rx; now = System.currentTimeMillis()
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp).padding(top = 12.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_demon), null, Modifier.size(34.dp), tint = BD.ember)
            Spacer(Modifier.width(8.dp))
            Text(buildAnnotatedString {
                append("BLACK"); withStyle(SpanStyle(color = BD.ember)) { append("DEMON") }
            }, color = BD.text, fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            Spacer(Modifier.weight(1f))
            RoundIconButton(R.drawable.ic_user, "Профиль и подписка") { go(Screen.PROFILE) }
        }

        Column(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            StatusPill(status)
            Text(if (status == Status.OFF) "Ты на виду." else "Ты невидим.",
                color = BD.text, fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 16.dp))
            Text(when (status) {
                Status.OFF -> "Нажми — и исчезни."
                Status.CONNECTING -> "Демон пробивает путь…"
                Status.ON -> "Блокировка? Не смеши."
            }, color = BD.soft, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        }

        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { PowerButton(status, onToggle) }

        if (msg.isNotBlank()) Text(msg, color = BD.muted, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp))

        // Статистика
        Row(Modifier.fillMaxWidth().glass().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Stat("Загрузка", speed?.let { "%.1f".format(it) } ?: "—", "Мб/с", Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(34.dp).background(BD.divider))
            Stat("Пинг", lat?.toString() ?: "—", "мс", Modifier.weight(1f), pingColor(lat))
            Box(Modifier.width(1.dp).height(34.dp).background(BD.divider))
            val elapsed = if (since > 0 && status == Status.ON) ((now - since) / 1000).coerceAtLeast(0) else null
            Stat("В сети", elapsed?.let { "%d:%02d".format(it / 60, it % 60) } ?: "—", "мин", Modifier.weight(1f))
        }

        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.weight(1f).height(60.dp).glass(RoundedCornerShape(20.dp), fill = Color.White.copy(alpha = .07f))
                .clickable(onClickLabel = "Выбрать круг", role = Role.Button) { go(Screen.SERVERS) }
                .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(BD.ember.copy(alpha = .15f)), Alignment.Center) {
                    Text(if (cur != null) roman(sel + 1) else "?", color = BD.ember, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(if (cur != null) "Круг ${roman(sel + 1)}" else "Круг не выбран", color = BD.muted, fontSize = 11.sp)
                    Text(cur?.name ?: "Добавь подписку", color = BD.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(16.dp), tint = BD.muted)
            }
            Box(Modifier.size(60.dp).glass(RoundedCornerShape(20.dp), fill = Color.White.copy(alpha = .07f))
                .clickable(onClickLabel = "Приложения без VPN", role = Role.Button) { go(Screen.BYPASS) }, Alignment.Center) {
                Icon(painterResource(R.drawable.ic_apps), "Приложения без VPN", Modifier.size(22.dp), tint = BD.text)
            }
        }

        val days = daysLeft(info)
        Text(buildAnnotatedString {
            append("Ранг: ")
            withStyle(SpanStyle(color = BD.emberSoft, fontWeight = FontWeight.SemiBold)) { append(if (days != null) "активен" else "выбрать") }
            if (days != null) append(" · ещё $days дн.")
        }, color = BD.muted, fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).clickable(role = Role.Button) { go(Screen.PLANS) }.padding(vertical = 6.dp))
    }
}

@Composable
private fun StatusPill(status: Status) {
    val (text, c) = when (status) {
        Status.ON -> "Защищено" to BD.ember
        Status.CONNECTING -> "Подключение" to BD.gold
        Status.OFF -> "Не защищено" to BD.muted
    }
    Row(Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = .12f))
        .border(1.dp, c.copy(alpha = .35f), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(8.dp))
        Text(text, color = if (status == Status.ON) BD.emberSoft else BD.soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Stat(label: String, value: String, unit: String, modifier: Modifier, valueColor: Color = BD.text) =
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Caps(label)
        Text(buildAnnotatedString {
            append(value); withStyle(SpanStyle(color = BD.muted, fontSize = 11.sp)) { append(" $unit") }
        }, color = valueColor, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
    }

@Composable
private fun PowerButton(status: Status, onClick: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        .45f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "p")
    val heat = when (status) { Status.ON -> 1f; Status.CONNECTING -> pulse; Status.OFF -> .12f }
    val on = status != Status.OFF
    Box(Modifier.size(236.dp).clip(CircleShape)
        .background(Brush.radialGradient(listOf(BD.ember.copy(alpha = .30f * heat), BD.ember.copy(alpha = .07f * heat), Color.Transparent)))
        .border(1.dp, BD.ember.copy(alpha = .05f + .22f * heat), CircleShape), Alignment.Center) {
        Box(Modifier.size(186.dp).glass(CircleShape, fill = Color.White.copy(alpha = .05f)), Alignment.Center) {
            Box(Modifier.size(128.dp).clip(CircleShape)
                .background(if (on) Brush.radialGradient(listOf(BD.emberHot, BD.ember, BD.emberDeep))
                            else Brush.radialGradient(listOf(Color(0xFF3A3434), Color(0xFF1A1616))))
                .clickable(onClickLabel = if (on) "Отключить VPN" else "Подключить VPN", role = Role.Button, onClick = onClick),
                Alignment.Center) {
                Icon(painterResource(R.drawable.ic_power), if (on) "Отключить VPN" else "Подключить VPN",
                    Modifier.size(46.dp), tint = if (on) Color.White else BD.soft)
            }
        }
    }
}

/* ───────────── круги (серверы) ───────────── */

@Composable
private fun ServersScreen(vm: MainViewModel, back: () -> Unit) {
    val servers by vm.servers.collectAsState()
    val sel by vm.selected.collectAsState()
    val pings by vm.pings.collectAsState()
    val manual by vm.manual.collectAsState()
    val pinging by vm.pinging.collectAsState()
    LaunchedEffect(Unit) { vm.pingAll() }
    val cur = servers.getOrNull(sel)

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 22.dp), contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Header("Круги", back)
            Lead("Демон сам выбирает самый быстрый круг. Можно указать вручную.")
        }
        if (cur != null) item {
            Row(Modifier.padding(top = 12.dp).fillMaxWidth().glass(RoundedCornerShape(22.dp),
                fill = BD.ember.copy(alpha = .14f), stroke = BD.ember.copy(alpha = .45f)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                CircleNum(roman(sel + 1), hot = true, size = 44)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(cur.name, color = BD.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(if (manual) "Выбран вручную" else "Выбран по пингу", color = BD.emberSoft, fontSize = 12.sp)
                }
                Text(pings[sel]?.let { "$it мс" } ?: "—", color = pingColor(pings[sel]), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            if (manual) Text("Вернуть автовыбор", color = BD.ember, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp).clickable(role = Role.Button) { vm.autoPick() }.padding(vertical = 8.dp))
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Caps("Все круги"); Spacer(Modifier.weight(1f))
                Text(if (pinging) "Меряю пинг…" else "Перепроверить", color = BD.ember, fontSize = 12.sp,
                    modifier = Modifier.clickable(enabled = !pinging, role = Role.Button) { vm.pingAll() }.padding(6.dp))
            }
        }
        if (servers.isEmpty()) item { Text("Кругов нет — добавь подписку в профиле.", color = BD.muted, fontSize = 14.sp) }
        itemsIndexed(servers) { i, s ->
            Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).glass(RoundedCornerShape(20.dp), fill = BD.glass.copy(alpha = .05f),
                stroke = if (i == sel) BD.ember.copy(alpha = .5f) else Color.White.copy(alpha = .10f))
                .clickable(role = Role.Button) { vm.select(i, byUser = true); back() }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                CircleNum(roman(i + 1))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(s.name, color = BD.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(s.host, color = BD.muted, fontSize = 12.sp, maxLines = 1)
                }
                Box(Modifier.size(8.dp).clip(CircleShape).background(pingColor(pings[i])))
                Spacer(Modifier.width(8.dp))
                Text(pings[i]?.let { "$it мс" } ?: if (pinging) "…" else "нет", color = pingColor(pings[i]), fontSize = 14.sp)
            }
        }
    }
}

/* ───────────── ранги ───────────── */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlansScreen(back: () -> Unit, onBot: () -> Unit) {
    var picked by rememberSaveable { mutableIntStateOf(PLANS.indexOfFirst { it.featured }.coerceAtLeast(0)) }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp).padding(top = 12.dp, bottom = 16.dp)) {
        Header("Выбери ранг", back)
        Lead("Чем выше ранг — тем больше устройств и мощнее защита.")
        Column(Modifier.weight(1f).padding(top = 20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PLANS.forEachIndexed { i, p ->
                val active = i == picked
                Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp),
                    fill = if (active) BD.ember.copy(alpha = .16f) else BD.glass.copy(alpha = .05f),
                    stroke = when { active -> BD.ember; p.gold -> BD.gold.copy(alpha = .45f); else -> Color.White.copy(alpha = .10f) })
                    .selectable(active, role = Role.RadioButton) { picked = i }.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, color = if (p.gold) BD.gold else BD.text, fontSize = if (p.featured) 19.sp else 17.sp,
                            fontWeight = if (p.featured) FontWeight.Black else FontWeight.Bold)
                        if (p.featured) {
                            Spacer(Modifier.width(8.dp))
                            Text("ВЫБОР СТАИ", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .6.sp,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(BD.ember).padding(horizontal = 8.dp, vertical = 3.dp))
                        }
                    }
                    Text(p.terms, color = if (active) BD.emberSoft else BD.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    if (p.perks.isNotEmpty()) FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        p.perks.forEach {
                            Text(it, color = BD.text, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = .08f)).padding(horizontal = 10.dp, vertical = 5.dp))
                        }
                    }
                }
            }
        }
        Button(onBot, Modifier.fillMaxWidth().height(58.dp).padding(top = 0.dp), shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BD.ember, contentColor = Color.White)) {
            Text("Стать ${PLANS[picked].name}", fontSize = 15.sp, fontWeight = FontWeight.Black, letterSpacing = .6.sp)
        }
        Text("Оплата через Telegram-бот", color = BD.muted, fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
    }
}

/* ───────────── мимо демона (исключения) ───────────── */

@Composable
private fun BypassScreen(vm: MainViewModel, back: () -> Unit) {
    val apps by vm.apps.collectAsState()
    val bypass by vm.bypass.collectAsState()
    val status by VpnState.status.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.loadApps() }
    val shown = remember(apps, query) { if (query.isBlank()) apps else apps.filter { it.label.contains(query.trim(), ignoreCase = true) } }

    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp).padding(top = 12.dp, bottom = 16.dp)) {
        Header("Мимо демона", back)
        Lead("Эти приложения ходят в сеть напрямую — банки и госсервисы не заметят VPN.")
        Row(Modifier.padding(top = 18.dp).fillMaxWidth().height(48.dp).glass(RoundedCornerShape(16.dp)).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(18.dp), tint = BD.muted)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Найти приложение", color = BD.muted, fontSize = 15.sp)
                BasicTextField(query, { query = it }, singleLine = true, cursorBrush = SolidColor(BD.ember),
                    textStyle = TextStyle(color = BD.text, fontSize = 15.sp), modifier = Modifier.fillMaxWidth())
            }
        }
        if (apps.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            CircularProgressIndicator(color = BD.ember)
        } else LazyColumn(Modifier.weight(1f).padding(top = 14.dp).glass()) {
            items(shown, key = { it.pkg }) { a ->
                val on = a.pkg in bypass
                Row(Modifier.fillMaxWidth().heightIn(min = 62.dp)
                    .toggleable(on, role = Role.Switch) { vm.toggleBypass(a.pkg) }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (a.icon != null) Image(a.icon, null, Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)))
                    else Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFF2A2626)), Alignment.Center) {
                        Text(a.label.take(1).uppercase(), color = BD.text, fontWeight = FontWeight.Bold)
                    }
                    Text(a.label, color = BD.text, fontSize = 15.sp, maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                    Switch(on, null, colors = SwitchDefaults.colors(
                        checkedTrackColor = BD.ember, checkedThumbColor = Color.White, checkedBorderColor = BD.ember,
                        uncheckedTrackColor = Color.White.copy(alpha = .16f), uncheckedThumbColor = Color.White,
                        uncheckedBorderColor = Color.Transparent))
                }
            }
        }
        Text("Выбрано: ${bypass.size} · остальное идёт через BlackDemon" +
                if (status == Status.ON) "\nИзменения применятся при следующем подключении" else "",
            color = BD.muted, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 17.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
    }
}

/* ───────────── профиль и подписка ───────────── */

@Composable
private fun ProfileScreen(vm: MainViewModel, back: () -> Unit, onBot: () -> Unit) {
    val sub by vm.subUrl.collectAsState()
    val busy by vm.busy.collectAsState()
    val msg by vm.message.collectAsState()
    val info by vm.userInfo.collectAsState()
    val provider by vm.provider.collectAsState()
    var text by remember(sub) { mutableStateOf(sub.ifBlank { Config.SUB_HOST + "/" }) }
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
    val days = daysLeft(info)

    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp).padding(top = 12.dp, bottom = 16.dp).verticalScroll(rememberScrollState())) {
        Header("Профиль", back)
        Row(Modifier.padding(top = 20.dp).fillMaxWidth().glass().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_demon), null, Modifier.size(52.dp), tint = BD.ember)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(provider.ifBlank { "BlackDemon" }, color = BD.text, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1)
                Text(if (days != null) "Подписка: ещё $days дн." else "Подписка не добавлена", color = BD.emberSoft, fontSize = 13.sp)
            }
        }
        Column(Modifier.padding(top = 14.dp).fillMaxWidth().glass().padding(16.dp)) {
            Caps("Ссылка или токен")
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(top = 10.dp), singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BD.ember, unfocusedBorderColor = BD.glassStroke,
                    focusedTextColor = BD.text, unfocusedTextColor = BD.text, cursorColor = BD.ember))
            Button({ vm.addSubscription(text) }, Modifier.padding(top = 12.dp).fillMaxWidth().height(52.dp), enabled = !busy,
                shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = BD.ember, contentColor = Color.White)) {
                Text(if (busy) "Загрузка…" else "Добавить / обновить", fontWeight = FontWeight.Bold)
            }
            if (msg.isNotBlank()) Text(msg, color = BD.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
            Text("Ссылка ${Config.SUB_HOST.removePrefix("https://")}/… из буфера обмена добавится сама.",
                color = BD.muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 10.dp))
        }
        OutlinedButton(onBot, Modifier.padding(top = 14.dp).fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, BD.glassStroke)) {
            Text("Открыть бота", color = BD.text, fontWeight = FontWeight.SemiBold)
        }
        OutlinedButton({ vm.clear() }, Modifier.padding(top = 10.dp).fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, BD.ember.copy(alpha = .5f))) {
            Text("Удалить подписку", color = BD.ember, fontWeight = FontWeight.SemiBold)
        }
        Text("BlackDemon $version", color = BD.muted, fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp))
    }
}
