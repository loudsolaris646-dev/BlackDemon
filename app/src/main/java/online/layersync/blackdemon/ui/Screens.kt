package online.layersync.blackdemon.ui

import android.net.TrafficStats
import android.os.Process
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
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
import online.layersync.blackdemon.data.CountryGroup
import online.layersync.blackdemon.data.PLANS
import online.layersync.blackdemon.data.daysLeft
import online.layersync.blackdemon.data.formatBytes
import online.layersync.blackdemon.data.groupCountries
import online.layersync.blackdemon.data.trafficOf
import online.layersync.blackdemon.vpn.Status
import online.layersync.blackdemon.vpn.VpnState

private enum class Tab { HOME, CABINET, SETTINGS }
private enum class Picker { NONE, WHITE, BYPASS }

@Composable
fun BlackDemonApp(vm: MainViewModel, onToggle: () -> Unit, onBot: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var picker by rememberSaveable { mutableStateOf(Picker.NONE) }
    BackHandler(enabled = picker != Picker.NONE || tab != Tab.HOME) {
        if (picker != Picker.NONE) picker = Picker.NONE else tab = Tab.HOME
    }
    Box(Modifier.fillMaxSize().background(BD.bg).drawBehind {
        drawRect(Brush.radialGradient(
            0f to BD.glowCool.copy(alpha = .55f), 1f to Color.Transparent,
            center = Offset(size.width * .5f, size.height * .08f), radius = size.maxDimension * .7f))
        drawRect(Brush.radialGradient(
            0f to BD.glowWarm.copy(alpha = .85f), .5f to BD.glowMid, 1f to Color.Transparent,
            center = Offset(size.width * .5f, size.height * .48f), radius = size.maxDimension * .55f))
    }) {
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            when (picker) {
                Picker.WHITE -> AppPicker(vm, white = true) { picker = Picker.NONE }
                Picker.BYPASS -> AppPicker(vm, white = false) { picker = Picker.NONE }
                Picker.NONE -> {
                    when (tab) {
                        Tab.HOME -> HomeScreen(vm, onToggle, openWhite = { picker = Picker.WHITE })
                        Tab.CABINET -> CabinetScreen(vm, onBot)
                        Tab.SETTINGS -> SettingsScreen(vm, openWhite = { picker = Picker.WHITE }, openBypass = { picker = Picker.BYPASS })
                    }
                    BottomMenu(tab, Modifier.align(Alignment.BottomCenter)) { tab = it }
                }
            }
        }
    }
}

@Composable
private fun BottomMenu(tab: Tab, modifier: Modifier, onPick: (Tab) -> Unit) {
    Row(modifier.padding(horizontal = 22.dp).padding(bottom = 10.dp)
        .fillMaxWidth().height(58.dp).glass(RoundedCornerShape(29.dp)).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        MenuItem("Главная", R.drawable.ic_home, tab == Tab.HOME, Modifier.weight(1f)) { onPick(Tab.HOME) }
        MenuItem("Кабинет", R.drawable.ic_user, tab == Tab.CABINET, Modifier.weight(1f)) { onPick(Tab.CABINET) }
        MenuItem("Настройки", R.drawable.ic_settings, tab == Tab.SETTINGS, Modifier.weight(1f)) { onPick(Tab.SETTINGS) }
    }
}

@Composable
private fun MenuItem(label: String, icon: Int, on: Boolean, modifier: Modifier, click: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(if (on) BD.ember.copy(alpha = .18f) else Color.Transparent)
        .clickable(onClickLabel = label, role = Role.Tab, onClick = click).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(icon), label, Modifier.size(18.dp), tint = if (on) BD.emberSoft else BD.muted)
        Text(label, color = if (on) BD.text else BD.muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun pingColor(ms: Int?) = when {
    ms == null -> BD.muted
    ms < 80 -> BD.good
    ms < 200 -> BD.gold
    else -> BD.ember
}

/* ───────────── главный ───────────── */

@Composable
private fun HomeScreen(vm: MainViewModel, onToggle: () -> Unit, openWhite: () -> Unit) {
    val status by VpnState.status.collectAsState()
    val since by VpnState.since.collectAsState()
    val servers by vm.servers.collectAsState()
    val sel by vm.selected.collectAsState()
    val pings by vm.pings.collectAsState()
    val manual by vm.manual.collectAsState()
    val pinging by vm.pinging.collectAsState()
    val msg by vm.message.collectAsState()
    val route by vm.route.collectAsState()
    val white by vm.whitelist.collectAsState()
    val groups = remember(servers, pings) { groupCountries(servers, pings) }
    val current = groups.indexOfFirst { g -> g.hops.any { it.index == sel } }.let { if (it < 0) 0 else it }
    val country = groups.getOrNull(current)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var speed by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(Unit) { if (pings.isEmpty() && servers.isNotEmpty()) vm.pingAll() }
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
    fun shift(dir: Int) {
        if (groups.isEmpty()) return
        val next = groups[Math.floorMod(current + dir, groups.size)]
        vm.select(next.bestIndex(), byUser = true)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 78.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_demon), null, Modifier.size(28.dp), tint = BD.ember)
            Spacer(Modifier.width(8.dp))
            Text(buildAnnotatedString {
                append("BLACK"); withStyle(SpanStyle(color = BD.ember)) { append("DEMON") }
            }, color = BD.text, fontSize = 16.sp, fontWeight = FontWeight.Black, letterSpacing = 1.1.sp)
            Spacer(Modifier.weight(1f))
            StatusDot(status)
        }
        CountryCard(country, groups.size, manual, pinging, ::shift) { vm.autoPick() }
        if (country != null) TransportRow(country, sel, !manual, { vm.autoPick() }) { vm.select(it, byUser = true) }
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { PowerButton(status, onToggle) }
        if (msg.isNotBlank()) Text(msg, color = BD.emberSoft, fontSize = 12.sp, textAlign = TextAlign.Center,
            lineHeight = 16.sp, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
        WhiteListBar(route == "whitelist", white.size, openWhite) { on ->
            vm.setRoute(if (on) "whitelist" else "all")
            if (on && white.isEmpty()) openWhite()
        }
        val elapsed = if (since > 0 && status == Status.ON) ((now - since) / 1000).coerceAtLeast(0) else null
        Text(buildAnnotatedString {
            append(speed?.let { "%.1f Мб/с".format(it) } ?: "— Мб/с")
            append("   ·   ")
            append(elapsed?.let { "%d:%02d".format(it / 60, it % 60) } ?: "00:00")
        }, color = BD.muted, fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

@Composable
private fun StatusDot(status: Status) {
    val (t, c) = when (status) {
        Status.ON -> "Защищено" to BD.good
        Status.CONNECTING -> "Связь…" to BD.gold
        Status.OFF -> "Не в сети" to BD.muted
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(6.dp))
        Text(t, color = BD.soft, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun CountryCard(country: CountryGroup?, count: Int, manual: Boolean, pinging: Boolean, shift: (Int) -> Unit, auto: () -> Unit) {
    Row(Modifier.padding(top = 14.dp).fillMaxWidth().glass(RoundedCornerShape(26.dp)).padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        RoundHit(R.drawable.ic_back, "Предыдущая страна", enabled = count > 1) { shift(-1) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(country?.flag ?: "●", fontSize = 22.sp)
            Text(country?.title ?: "Нет страны", color = BD.text, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1)
            val ping = country?.bestPing
            Text(when {
                country == null -> "Добавь подписку в кабинете"
                pinging && ping == null -> "Смотрю доступность…"
                ping != null -> "$ping мс · ${country.hops.size} транспорта"
                else -> "нет ответа · ${country.hops.size} транспорта"
            }, color = pingColor(ping), fontSize = 12.sp)
            Text(if (manual) "вручную · включить авто" else "автовыбор транспорта",
                color = if (manual) BD.emberSoft else BD.muted, fontSize = 11.sp,
                modifier = Modifier.clickable(enabled = manual, role = Role.Button, onClick = auto).padding(top = 2.dp))
        }
        RoundHit(R.drawable.ic_chevron_right, "Следующая страна", enabled = count > 1) { shift(1) }
    }
}

@Composable
private fun RoundHit(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) =
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick),
        Alignment.Center) {
        Icon(painterResource(icon), label, Modifier.size(18.dp), tint = if (enabled) BD.text else BD.muted.copy(alpha = .4f))
    }

@Composable
private fun TransportRow(country: CountryGroup, selected: Int, auto: Boolean, onAuto: () -> Unit, onPick: (Int) -> Unit) {
    Row(Modifier.padding(top = 10.dp).fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.clip(RoundedCornerShape(16.dp))
            .then(if (auto) Modifier.glass(RoundedCornerShape(16.dp), fill = BD.ember.copy(alpha = .16f), stroke = BD.ember)
            else Modifier.glass(RoundedCornerShape(16.dp)))
            .clickable(role = Role.Button, onClick = onAuto)
            .padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text("Авто", color = if (auto) BD.text else BD.soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(if (auto) "по пингу" else "выкл", color = if (auto) BD.emberSoft else BD.muted, fontSize = 11.sp)
        }
        country.hops.forEach { hop ->
            val on = hop.index == selected
            Column(Modifier.clip(RoundedCornerShape(16.dp))
                .then(if (on) Modifier.glass(RoundedCornerShape(16.dp), fill = BD.ember.copy(alpha = .16f), stroke = BD.ember)
                else Modifier.glass(RoundedCornerShape(16.dp)))
                .clickable(role = Role.Button) { onPick(hop.index) }
                .padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(hop.transport, color = if (on) BD.text else BD.soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(hop.ping?.let { "$it мс" } ?: "нет", color = pingColor(hop.ping), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun WhiteListBar(on: Boolean, count: Int, open: () -> Unit, toggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp),
        fill = if (on) BD.ember.copy(alpha = .12f) else BD.glass,
        stroke = if (on) BD.ember else Color.White).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(onClickLabel = "Список WhiteList", role = Role.Button, onClick = open)) {
            Text("WhiteList", color = BD.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(if (on) "Только $count приложений через туннель" else "Выкл · весь трафик через туннель",
                color = BD.muted, fontSize = 12.sp)
        }
        Switch(on, toggle, colors = SwitchDefaults.colors(
            checkedTrackColor = BD.ember, checkedThumbColor = Color.White, checkedBorderColor = BD.ember,
            uncheckedTrackColor = Color.White.copy(alpha = .16f), uncheckedThumbColor = Color.White,
            uncheckedBorderColor = Color.Transparent))
    }
}

@Composable
private fun PowerButton(status: Status, onClick: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        .45f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "p")
    val heat = when (status) { Status.ON -> 1f; Status.CONNECTING -> pulse; Status.OFF -> .12f }
    val on = status != Status.OFF
    Box(Modifier.size(228.dp).clip(CircleShape)
        .background(Brush.radialGradient(listOf(BD.ember.copy(alpha = .34f * heat), Color.Transparent)))
        .border(1.dp, Color.White.copy(alpha = .08f + .2f * heat), CircleShape), Alignment.Center) {
        Box(Modifier.size(176.dp).glass(CircleShape), Alignment.Center) {
            Box(Modifier.size(118.dp).clip(CircleShape)
                .background(if (on) Brush.radialGradient(listOf(BD.emberHot, BD.ember, BD.emberDeep))
                else Brush.radialGradient(listOf(Color(0xFF3A3434), Color(0xFF161416))))
                .clickable(onClickLabel = if (on) "Отключить" else "Подключить", role = Role.Button, onClick = onClick),
                Alignment.Center) {
                Icon(painterResource(R.drawable.ic_power), if (on) "Отключить" else "Подключить",
                    Modifier.size(42.dp), tint = if (on) Color.White else BD.soft)
            }
        }
    }
}

/* ───────────── кабинет ───────────── */

@Composable
private fun CabinetScreen(vm: MainViewModel, onBot: () -> Unit) {
    val sub by vm.subUrl.collectAsState()
    val subAt by vm.subAt.collectAsState()
    val busy by vm.busy.collectAsState()
    val msg by vm.message.collectAsState()
    val info by vm.userInfo.collectAsState()
    val provider by vm.provider.collectAsState()
    var text by remember(sub) { mutableStateOf(sub) }
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
    val days = daysLeft(info)
    val traffic = trafficOf(info)
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())
        .padding(top = 12.dp, bottom = 88.dp)) {
        Text("Личный кабинет", color = BD.text, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Text("Панель подписки и бот", color = BD.soft, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        Row(Modifier.padding(top = 16.dp).fillMaxWidth().glass().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_demon), null, Modifier.size(46.dp), tint = BD.ember)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(provider.ifBlank { "BlackDemon" }, color = BD.text, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1)
                Text(when {
                    days != null -> "Синхронизировано · ещё $days дн."
                    sub.isBlank() -> "Подписка не привязана"
                    else -> "Срок в панели не указан"
                }, color = BD.emberSoft, fontSize = 13.sp)
            }
        }
        if (traffic != null) {
            val used = traffic[0] + traffic[1]
            val total = traffic[2]
            Column(Modifier.padding(top = 12.dp).fillMaxWidth().glass().padding(16.dp)) {
                Text("Трафик с панели", color = BD.muted, fontSize = 12.sp)
                Text(if (total > 0) "${formatBytes(used)} из ${formatBytes(total)}" else formatBytes(used),
                    color = BD.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                if (total > 0) LinearProgressIndicator(
                    { (used.toFloat() / total).coerceIn(0f, 1f) },
                    Modifier.padding(top = 10.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp)),
                    color = BD.ember, trackColor = Color.White.copy(alpha = .08f))
            }
        }
        Button({ vm.refresh() }, Modifier.padding(top = 14.dp).fillMaxWidth().height(52.dp), enabled = sub.isNotBlank() && !busy,
            shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = BD.ember, contentColor = Color.White)) {
            Text(if (busy) "Синхронизация…" else "Синхронизировать с панелью", fontWeight = FontWeight.Bold)
        }
        Text(subAge(subAt), color = BD.muted, fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        OutlinedButton(onBot, Modifier.padding(top = 10.dp).fillMaxWidth().height(50.dp), shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = .22f))) {
            Text("Кабинет в Telegram-боте", color = BD.text, fontWeight = FontWeight.SemiBold)
        }
        Text("Ранги", color = BD.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
        PLANS.forEach { p ->
            Column(Modifier.padding(bottom = 8.dp).fillMaxWidth().glass(RoundedCornerShape(20.dp),
                stroke = if (p.featured) BD.ember else Color.White).padding(14.dp)) {
                Text(p.name, color = if (p.gold) BD.gold else BD.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(p.terms, color = BD.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                if (p.perks.isNotEmpty()) Text(p.perks.joinToString(" · "), color = BD.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        Text("Оплата ранга — в боте. После оплаты нажми синхронизацию.", color = BD.muted, fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 8.dp))
        Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
            Text("Ссылка или токен панели", color = BD.muted, fontSize = 12.sp)
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BD.ember, unfocusedBorderColor = BD.glassStroke,
                    focusedTextColor = BD.text, unfocusedTextColor = BD.text, cursorColor = BD.ember))
            Button({ vm.addSubscription(text) }, Modifier.padding(top = 10.dp).fillMaxWidth().height(48.dp), enabled = !busy,
                shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = .12f), contentColor = BD.text)) {
                Text(if (busy) "Загрузка…" else "Привязать подписку", fontWeight = FontWeight.SemiBold)
            }
            if (msg.isNotBlank()) Text(msg, color = BD.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Text("Удалить подписку", color = BD.ember, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp).clickable(role = Role.Button) { vm.clear() }.padding(8.dp))
        Text("BlackDemon $version", color = BD.muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/* ───────────── настройки ───────────── */

@Composable
private fun SettingsScreen(vm: MainViewModel, openWhite: () -> Unit, openBypass: () -> Unit) {
    val net by vm.net.collectAsState()
    val route by vm.route.collectAsState()
    val white by vm.whitelist.collectAsState()
    val bypass by vm.bypass.collectAsState()
    val status by VpnState.status.collectAsState()
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())
        .padding(top = 12.dp, bottom = 88.dp)) {
        Text("Настройки", color = BD.text, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Text("Сеть и маршруты", color = BD.soft, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
        Section("Оптимизация сети")
        Segmented(listOf("auto" to "Авто", "lte" to "LTE", "wifi" to "Wi‑Fi"), net) { vm.setNet(it) }
        Text(when (net) {
            "lte" -> "Мобильная сеть: MTU 1280 и блок QUIC. Меньше обрывов на LTE."
            "wifi" -> "Wi‑Fi: MTU 1420, QUIC не режется."
            else -> "Само смотрит тип сети и ставит профиль LTE или Wi‑Fi."
        }, color = BD.muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp))
        Section("Маршрутизация")
        RouteOption("all", "Весь трафик", "Всё через туннель, кроме списка «мимо»", route) { vm.setRoute("all") }
        RouteOption("whitelist", "WhiteList", "Только отмеченные приложения · ${whiteCount(white)}", route) { vm.setRoute("whitelist") }
        RouteOption("ru", "Обход российских сайтов", "Яндекс, VK, Mail, Avito, Госуслуги, .ru и IP России — напрямую с телефона", route) { vm.setRoute("ru") }
        Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassLink("WhiteList", "${white.size}", Modifier.weight(1f), openWhite)
            GlassLink("Мимо туннеля", "${bypass.size}", Modifier.weight(1f), openBypass)
        }
        Text("Изменения применятся при следующем подключении." +
                if (status == Status.ON) " Сейчас туннель уже поднят — переподключись." else "",
            color = BD.muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 16.dp))
    }
}

private fun whiteCount(set: Set<String>) = if (set.isEmpty()) "список пуст" else "${set.size} шт."

private fun subAge(at: Long): String {
    if (at <= 0L) return "Подписка обновится при открытии"
    val min = ((System.currentTimeMillis() - at) / 60_000L).toInt().coerceAtLeast(0)
    val whenText = when {
        min < 1 -> "только что"
        min < 60 -> "$min мин назад"
        else -> "${min / 60} ч назад"
    }
    return "Автообновление · $whenText"
}

@Composable
private fun Section(t: String) =
    Text(t, color = BD.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))

@Composable
private fun Segmented(options: List<Pair<String, String>>, current: String, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).padding(4.dp)) {
        options.forEach { (id, label) ->
            val on = id == current
            Box(Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(14.dp))
                .background(if (on) BD.ember else Color.Transparent)
                .clickable(role = Role.Button) { onPick(id) }, Alignment.Center) {
                Text(label, color = if (on) Color.White else BD.soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun RouteOption(id: String, title: String, sub: String, current: String, pick: () -> Unit) {
    val on = id == current
    Row(Modifier.padding(bottom = 8.dp).fillMaxWidth().glass(RoundedCornerShape(18.dp),
        fill = if (on) BD.ember.copy(alpha = .14f) else BD.glass, stroke = if (on) BD.ember else Color.White)
        .selectable(on, role = Role.RadioButton, onClick = pick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = BD.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = BD.muted, fontSize = 12.sp)
        }
        Box(Modifier.size(18.dp).clip(CircleShape).border(1.5.dp, if (on) BD.ember else BD.muted, CircleShape), Alignment.Center) {
            if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(BD.ember))
        }
    }
}

@Composable
private fun GlassLink(title: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.glass(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = onClick).padding(14.dp)) {
        Text(title, color = BD.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = BD.emberSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

/* ───────────── списки приложений ───────────── */

@Composable
private fun AppPicker(vm: MainViewModel, white: Boolean, back: () -> Unit) {
    val apps by vm.apps.collectAsState()
    val whiteSet by vm.whitelist.collectAsState()
    val bypass by vm.bypass.collectAsState()
    val picked = if (white) whiteSet else bypass
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.loadApps() }
    val shown = remember(apps, query) { if (query.isBlank()) apps else apps.filter { it.label.contains(query.trim(), true) } }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundHit(R.drawable.ic_back, "Назад", true, back)
            Spacer(Modifier.width(8.dp))
            Text(if (white) "WhiteList" else "Мимо туннеля", color = BD.text, fontSize = 22.sp, fontWeight = FontWeight.Black)
        }
        Text(if (white) "Только эти приложения ходят через BlackDemon."
        else "Эти приложения идут напрямую. Остальное — через туннель.",
            color = BD.soft, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
        Row(Modifier.padding(top = 12.dp).fillMaxWidth().height(46.dp).glass(RoundedCornerShape(16.dp)).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(18.dp), tint = BD.muted)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Найти", color = BD.muted, fontSize = 15.sp)
                BasicTextField(query, { query = it }, singleLine = true, cursorBrush = SolidColor(BD.ember),
                    textStyle = TextStyle(color = BD.text, fontSize = 15.sp), modifier = Modifier.fillMaxWidth())
            }
        }
        if (apps.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { CircularProgressIndicator(color = BD.ember) }
        else LazyColumn(Modifier.weight(1f).padding(top = 12.dp).glass()) {
            items(shown, key = { it.pkg }) { a ->
                val on = a.pkg in picked
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp)
                    .toggleable(on, role = Role.Switch) { if (white) vm.toggleWhitelist(a.pkg) else vm.toggleBypass(a.pkg) }
                    .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (a.icon != null) Image(a.icon, null, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
                    else Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF2A2626)), Alignment.Center) {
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
        Text("Отмечено: ${picked.size}", color = BD.muted, fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
    }
}
