package online.layersync.blackdemon.ui

import android.content.Intent
import android.net.TrafficStats
import android.net.Uri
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import online.layersync.blackdemon.MainViewModel
import online.layersync.blackdemon.R
import online.layersync.blackdemon.data.Config
import online.layersync.blackdemon.data.CountryGroup
import online.layersync.blackdemon.data.Server
import online.layersync.blackdemon.data.daysLeft
import online.layersync.blackdemon.data.formatBytes
import online.layersync.blackdemon.data.groupCountries
import online.layersync.blackdemon.data.placeOf
import online.layersync.blackdemon.data.trafficOf
import online.layersync.blackdemon.data.transportOf
import online.layersync.blackdemon.vpn.Status
import online.layersync.blackdemon.vpn.VpnState

private enum class Tab { HOME, KEYS, SUPPORT, NEWS, CABINET }
private enum class Overlay { NONE, WHITE, BYPASS, SETTINGS, COUNTRIES }

@Composable
fun BlackDemonApp(vm: MainViewModel, onToggle: () -> Unit, onBot: () -> Unit) {
    var tabName by rememberSaveable { mutableStateOf(Tab.HOME.name) }
    var overName by rememberSaveable { mutableStateOf(Overlay.NONE.name) }
    val tab = runCatching { Tab.valueOf(tabName) }.getOrDefault(Tab.HOME)
    val overlay = runCatching { Overlay.valueOf(overName) }.getOrDefault(Overlay.NONE)
    fun tabTo(t: Tab) { tabName = t.name }
    fun overTo(o: Overlay) { overName = o.name }
    BackHandler(enabled = overlay != Overlay.NONE || tab != Tab.HOME) {
        if (overlay != Overlay.NONE) overTo(Overlay.NONE) else tabTo(Tab.HOME)
    }
    val ctx = LocalContext.current
    val open: (String) -> Unit = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }
    Box(Modifier.fillMaxSize().background(BD.bg).drawBehind {
        drawRect(Brush.radialGradient(
            0f to BD.glowWarm.copy(alpha = .55f), 1f to Color.Transparent,
            center = Offset(size.width * .5f, size.height * .42f), radius = size.minDimension * .85f))
    }) {
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            when (overlay) {
                Overlay.WHITE -> AppPicker(vm, white = true) { overTo(Overlay.NONE) }
                Overlay.BYPASS -> AppPicker(vm, white = false) { overTo(Overlay.NONE) }
                Overlay.SETTINGS -> SettingsScreen(vm, { overTo(Overlay.WHITE) }, { overTo(Overlay.BYPASS) }, { overTo(Overlay.NONE) })
                Overlay.COUNTRIES -> CountryPick(vm) { overTo(Overlay.NONE) }
                Overlay.NONE -> when (tab) {
                    Tab.HOME -> HomeScreen(vm, onToggle, openCountries = { overTo(Overlay.COUNTRIES) },
                        openApps = { overTo(Overlay.BYPASS) }, openSettings = { overTo(Overlay.SETTINGS) },
                        openNews = { tabTo(Tab.NEWS) })
                    Tab.KEYS -> KeysScreen(vm)
                    Tab.SUPPORT -> SupportScreen { open(Config.SUPPORT_URL) }
                    Tab.NEWS -> NewsScreen { open(Config.NEWS_URL) }
                    Tab.CABINET -> CabinetScreen(vm)
                }
            }
            if (overlay == Overlay.NONE) BottomMenu(tab, Modifier.align(Alignment.BottomCenter), ::tabTo)
        }
    }
}

@Composable
private fun BottomMenu(tab: Tab, modifier: Modifier, onPick: (Tab) -> Unit) {
    Row(modifier.padding(horizontal = 12.dp).padding(bottom = 6.dp)
        .fillMaxWidth().height(56.dp).tile(RoundedCornerShape(24.dp)).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        NavItem("Главная", R.drawable.ic_home, tab == Tab.HOME, Modifier.weight(1f)) { onPick(Tab.HOME) }
        NavItem("Ключи", R.drawable.ic_key, tab == Tab.KEYS, Modifier.weight(1f)) { onPick(Tab.KEYS) }
        NavItem("Поддержка", R.drawable.ic_chat, tab == Tab.SUPPORT, Modifier.weight(1f)) { onPick(Tab.SUPPORT) }
        NavItem("Новости", R.drawable.ic_news, tab == Tab.NEWS, Modifier.weight(1f)) { onPick(Tab.NEWS) }
        NavItem("Кабинет", R.drawable.ic_user, tab == Tab.CABINET, Modifier.weight(1f)) { onPick(Tab.CABINET) }
    }
}

@Composable
private fun NavItem(label: String, icon: Int, on: Boolean, modifier: Modifier, click: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(18.dp))
        .background(if (on) Color.White.copy(alpha = .08f) else Color.Transparent)
        .clickable(onClickLabel = label, role = Role.Tab, onClick = click).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(icon), label, Modifier.size(18.dp), tint = if (on) Color.White else BD.muted)
        Text(label, color = if (on) Color.White else BD.muted, fontSize = 10.sp, maxLines = 1)
    }
}

/* ───────────── главная ───────────── */

@Composable
private fun HomeScreen(
    vm: MainViewModel,
    onToggle: () -> Unit,
    openCountries: () -> Unit,
    openApps: () -> Unit,
    openSettings: () -> Unit,
    openNews: () -> Unit,
) {
    val status by VpnState.status.collectAsState()
    val servers by vm.servers.collectAsState()
    val sel by vm.selected.collectAsState()
    val pings by vm.pings.collectAsState()
    val pinging by vm.pinging.collectAsState()
    val busy by vm.busy.collectAsState()
    val msg by vm.message.collectAsState()
    val route by vm.route.collectAsState()
    val white by vm.whitelist.collectAsState()
    val bypass by vm.bypass.collectAsState()
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
    val groups = remember(servers, pings) { groupCountries(servers, pings) }
    val current = groups.indexOfFirst { g -> g.hops.any { it.index == sel } }.let { if (it < 0) 0 else it }
    val country = groups.getOrNull(current)
    val hop = country?.hops?.firstOrNull { it.index == sel } ?: country?.hops?.firstOrNull()
    val server = hop?.let { servers.getOrNull(it.index) }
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
            last = rx
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 72.dp)) {
        BrandBar(version, openNews)
        CountryBar(country, server, hop?.ping, status, openCountries)
        PowerRing(status, onToggle)
        Text(when {
            busy -> "Обновление активной подписки..."
            status == Status.CONNECTING -> "Подключение..."
            status == Status.ON -> speed?.let { "Загрузка %.1f Мб/с".format(it) } ?: "Туннель поднят"
            msg.isNotBlank() -> msg
            servers.isEmpty() -> "Добавь ключ с сайта подписки"
            else -> "Ключ на месте"
        }, color = BD.soft, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), Alignment.Center) { PingChip(hop?.ping, pinging) { vm.pingAll() } }
        WhiteBar(route == "whitelist", white.size, openSettings) { on ->
            vm.setRoute(if (on) "whitelist" else "all")
            if (on && white.isEmpty()) openApps()
        }
        Row(Modifier.padding(top = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CountryTile(groups, Modifier.weight(1f), openCountries)
            AppsTile(bypass.size, route == "whitelist", Modifier.weight(1f), openApps)
        }
    }
}

@Composable
private fun BrandBar(version: String, onBell: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_demon), null, Modifier.size(26.dp), tint = Color.White)
        Text("BLACKDEMON", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp, modifier = Modifier.padding(start = 8.dp))
        Text("  v$version", color = BD.muted, fontSize = 10.sp)
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClickLabel = "Новости", role = Role.Button, onClick = onBell), Alignment.Center) {
            Icon(painterResource(R.drawable.ic_bell), "Новости", Modifier.size(18.dp), tint = Color.White)
        }
    }
}

@Composable
private fun CountryBar(country: CountryGroup?, server: Server?, ping: Int?, status: Status, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().tile(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = open)
        .padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = .06f)), Alignment.Center) {
            Text(country?.flag ?: "●", fontSize = 20.sp)
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(country?.title ?: "Нет страны", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Icon(painterResource(R.drawable.ic_chevron), null, Modifier.padding(start = 2.dp).size(14.dp), tint = BD.muted)
            }
            Text(when {
                server == null -> "Нет ключа"
                ping != null && ping < 180 -> "Стабильный ключ"
                else -> transportOf(server.link)
            }, color = BD.muted, fontSize = 11.sp, maxLines = 1)
        }
        StatusPill(status)
    }
}

@Composable
private fun StatusPill(status: Status) {
    val (t, c) = when (status) {
        Status.ON -> "Защищено" to BD.good
        Status.CONNECTING -> "Связь…" to BD.gold
        Status.OFF -> "Отключено" to BD.muted
    }
    Row(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .06f)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(c))
        Text(t, color = BD.soft, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun PowerRing(status: Status, onClick: () -> Unit) {
    val on = status == Status.ON
    val connecting = status == Status.CONNECTING
    val pressSource = remember { MutableInteractionSource() }
    val pressed by pressSource.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.45f, stiffness = 420f), label = "press")
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        1f, 1.045f, infiniteRepeatable(tween(880), RepeatMode.Reverse), label = "pulse")
    val breathe by rememberInfiniteTransition(label = "breathe").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "breathe")
    val spin by rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "spin")
    val scale = press * if (on) pulse else 1f
    Box(Modifier.padding(top = 2.dp).fillMaxWidth().height(188.dp), Alignment.Center) {
        Canvas(Modifier.size(176.dp)) {
            drawCircle(BD.ember.copy(alpha = if (on || connecting) 0.10f * breathe else 0.04f), radius = size.minDimension * 0.5f)
        }
        Box(Modifier.size(150.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = pressSource, indication = null,
                onClickLabel = if (on || connecting) "Отключить" else "Подключить", role = Role.Button, onClick = onClick),
            Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(Color(0xFF121214), radius = size.minDimension * 0.36f)
                drawArc(Color.White.copy(alpha = .07f), 0f, 360f, false, style = stroke)
                drawArc(
                    brush = Brush.sweepGradient(listOf(BD.emberHot, BD.ember, Color.Transparent, BD.emberDeep.copy(alpha = .2f), BD.emberHot)),
                    startAngle = if (connecting) spin else -100f,
                    sweepAngle = if (connecting) 110f else if (on) 340f else 248f,
                    useCenter = false,
                    style = stroke,
                )
            }
            Icon(painterResource(R.drawable.ic_power), if (on || connecting) "Отключить" else "Подключить",
                Modifier.size(30.dp).graphicsLayer { if (connecting) rotationZ = spin * 0.12f }, tint = Color.White)
        }
    }
}

@Composable
private fun PingChip(ping: Int?, pinging: Boolean, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF1C1C1E))
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(2.dp).height(12.dp).background(Color.White.copy(alpha = .7f)))
        Text(if (pinging) "  …" else ping?.let { "  $it ms" } ?: "  — ms", color = Color.White, fontSize = 14.sp)
    }
}

@Composable
private fun WhiteBar(on: Boolean, count: Int, openSettings: () -> Unit, toggle: (Boolean) -> Unit) {
    Row(Modifier.padding(top = 10.dp).fillMaxWidth().tile(RoundedCornerShape(22.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_shield), null, Modifier.size(20.dp), tint = Color.White)
        Text("White list", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
        Text(if (on) "  $count" else "  Не активно", color = BD.muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Box(Modifier.size(32.dp).clip(CircleShape).clickable(onClickLabel = "Настройки", role = Role.Button, onClick = openSettings), Alignment.Center) {
            Icon(painterResource(R.drawable.ic_settings), "Настройки", Modifier.size(18.dp), tint = BD.muted)
        }
        Switch(on, toggle, colors = SwitchDefaults.colors(
            checkedTrackColor = BD.ember, checkedThumbColor = Color.White, checkedBorderColor = BD.ember,
            uncheckedTrackColor = Color(0xFF3A3A3C), uncheckedThumbColor = Color(0xFFBDBDBD),
            uncheckedBorderColor = Color.Transparent))
    }
}

@Composable
private fun CountryTile(groups: List<CountryGroup>, modifier: Modifier, open: () -> Unit) {
    Column(modifier.height(104.dp).tile(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = open).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Сменить страну", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            MiniIcon(R.drawable.ic_globe)
        }
        Text(if (groups.size > 1) "Выбор доступен" else "Одна страна", color = BD.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            groups.take(2).forEach { FlagDot(it.flag) }
            if (groups.size > 2) Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = .08f)), Alignment.Center) {
                Text("…", color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun AppsTile(bypass: Int, whiteOn: Boolean, modifier: Modifier, open: () -> Unit) {
    val active = whiteOn || bypass > 0
    Column(modifier.height(104.dp).tile(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = open).padding(12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text("Отдельные приложения", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f), lineHeight = 16.sp, maxLines = 2)
            MiniIcon(R.drawable.ic_apps)
        }
        Text(if (active) "Активно" else "Выключено", color = if (active) BD.good else BD.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.weight(1f))
        Text(when {
            whiteOn -> "White list · $bypass исключений"
            bypass > 0 -> "$bypass мимо туннеля"
            else -> "Все приложения через VPN"
        }, color = BD.muted, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun MiniIcon(icon: Int) =
    Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = .06f)), Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(15.dp), tint = BD.soft)
    }

@Composable
private fun FlagDot(flag: String) =
    Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = .08f)), Alignment.Center) {
        Text(flag, fontSize = 16.sp)
    }

@Composable
private fun CountryPick(vm: MainViewModel, back: () -> Unit) {
    val servers by vm.servers.collectAsState()
    val pings by vm.pings.collectAsState()
    val sel by vm.selected.collectAsState()
    val groups = remember(servers, pings) { groupCountries(servers, pings) }
    LaunchedEffect(Unit) { vm.pingAll() }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundHit(R.drawable.ic_back, "Назад", true, back)
            Text("Страна", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(start = 8.dp))
        }
        Text("Транспорт внутри страны выбирается сам — по пингу.", color = BD.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(groups, key = { it.title }) { g ->
                val on = g.hops.any { it.index == sel }
                Row(Modifier.fillMaxWidth().tile(RoundedCornerShape(18.dp))
                    .then(if (on) Modifier.border(1.dp, BD.ember, RoundedCornerShape(18.dp)) else Modifier)
                    .clickable(role = Role.Button) { vm.select(g.bestIndex(), byUser = true); back() }
                    .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(g.flag, fontSize = 26.sp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(g.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(g.hops.joinToString(" · ") { it.transport }, color = BD.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(g.bestPing?.let { "$it ms" } ?: "нет", color = pingColor(g.bestPing), fontSize = 14.sp)
                }
            }
        }
    }
}

private fun pingColor(ms: Int?) = when {
    ms == null -> BD.muted
    ms < 80 -> BD.good
    ms < 200 -> BD.gold
    else -> BD.ember
}

@Composable
private fun RoundHit(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) =
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick),
        Alignment.Center) {
        Icon(painterResource(icon), label, Modifier.size(18.dp), tint = if (enabled) Color.White else BD.muted)
    }

/* ───────────── ключи, поддержка, новости, кабинет ───────────── */

@Composable
private fun KeysScreen(vm: MainViewModel) {
    val servers by vm.servers.collectAsState()
    val sel by vm.selected.collectAsState()
    val pings by vm.pings.collectAsState()
    val sub by vm.subUrl.collectAsState()
    val busy by vm.busy.collectAsState()
    val msg by vm.message.collectAsState()
    val account by vm.account.collectAsState()
    var text by remember(sub) { mutableStateOf("") }
    val phone = remember { android.os.Build.MODEL ?: "Это устройство" }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()).padding(bottom = 88.dp)) {
        Text("Ключи", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ vm.refresh() }, Modifier.weight(1f).height(44.dp), enabled = sub.isNotBlank() && !busy,
                shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = BD.ember, contentColor = Color.White)) {
                Text(if (busy) "Обновляю…" else "Обновить", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Box(Modifier.weight(1f).height(44.dp).tile(RoundedCornerShape(14.dp))
                .clickable(enabled = sub.isNotBlank(), role = Role.Button) { vm.clear() }, Alignment.Center) {
                Text("Удалить", color = BD.ember, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
        Text("Ваши устройства", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        DeviceLine(phone, "Это устройство · Android")
        account.devices.forEach { DeviceLine(it.title, it.detail) }
        if (account.devices.isEmpty()) Text("Остальные появятся, когда зайдут с панели.", color = BD.muted, fontSize = 12.sp)
        Text("Ключи подписки", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        servers.forEachIndexed { i, s ->
            val place = placeOf(s.name)
            val on = i == sel
            Row(Modifier.padding(bottom = 8.dp).fillMaxWidth().tile(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button) { vm.select(i, byUser = true) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(place.flag, fontSize = 20.sp)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(s.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(transportOf(s.link), color = BD.muted, fontSize = 12.sp, maxLines = 1)
                }
                if (on) Box(Modifier.size(8.dp).clip(CircleShape).background(BD.ember))
                Text(pings[i]?.let { "  $it" } ?: "", color = pingColor(pings[i]), fontSize = 13.sp)
            }
        }
        if (servers.isEmpty()) Text("Ключей нет. Вставь токен с сайта подписки.", color = BD.muted, fontSize = 13.sp)
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
            placeholder = { Text("Токен sub.layersync.online", color = BD.muted, fontSize = 13.sp) },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BD.ember, unfocusedBorderColor = Color.White.copy(alpha = .12f),
                focusedTextColor = BD.text, unfocusedTextColor = BD.text, cursorColor = BD.ember))
        Button({ vm.addSubscription(text) }, Modifier.padding(top = 10.dp).fillMaxWidth().height(46.dp), enabled = !busy,
            shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = .1f), contentColor = Color.White)) {
            Text(if (busy) "Загрузка…" else "Добавить ключ", fontWeight = FontWeight.SemiBold)
        }
        if (msg.isNotBlank()) Text(msg, color = BD.emberSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun DeviceLine(title: String, detail: String) {
    Row(Modifier.padding(bottom = 8.dp).fillMaxWidth().tile(RoundedCornerShape(16.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(BD.good))
        Column(Modifier.padding(start = 10.dp)) {
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(detail, color = BD.muted, fontSize = 12.sp, maxLines = 1)
        }
    }
}

@Composable
private fun SupportScreen(open: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Поддержка", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        Text("Вопросы и продление — в сообществе Telegram.", color = BD.soft, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 18.dp))
        Column(Modifier.fillMaxWidth().tile(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClick = open).padding(18.dp)) {
            Text("Сообщество", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Открыть чат поддержки", color = BD.emberSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun NewsScreen(open: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 88.dp)) {
        Text("Новости", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 12.dp))
        Text("Лента сообщества, топик 1.", color = BD.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
        Column(Modifier.fillMaxWidth().tile(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClick = open).padding(18.dp)) {
            Text("Сообщество", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Открыть топик новостей", color = BD.emberSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun CabinetScreen(vm: MainViewModel) {
    val sub by vm.subUrl.collectAsState()
    val subAt by vm.subAt.collectAsState()
    val info by vm.userInfo.collectAsState()
    val account by vm.account.collectAsState()
    val clip = LocalClipboardManager.current
    val days = daysLeft(info)
    val traffic = trafficOf(info)
    val token = sub.trimEnd('/').substringAfterLast('/').substringBefore('?')
    val userId = account.userId.ifBlank { token }
    val login = account.login.ifBlank { "—" }
    val tariff = account.tariff.ifBlank { if (days != null) "Активна · $days дн." else "—" }
    val balance = account.balance.ifBlank { "—" }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()).padding(bottom = 88.dp)) {
        Text("Кабинет", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.padding(top = 14.dp).fillMaxWidth().tile(RoundedCornerShape(22.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_demon), null, Modifier.size(40.dp), tint = BD.ember)
            Column(Modifier.padding(start = 12.dp)) {
                Text(login.takeIf { it != "—" } ?: "BlackDemon", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(if (sub.isBlank()) "Подписка не привязана" else subAge(subAt), color = BD.muted, fontSize = 12.sp)
            }
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Баланс", balance, Modifier.weight(1f))
            StatTile("Тариф", tariff, Modifier.weight(1f))
        }
        Text("Данные для входа", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        CopyRow("Логин", login) { clip.setText(AnnotatedString(login)) }
        CopyRow("User ID", userId.ifBlank { "—" }) { if (userId.isNotBlank()) clip.setText(AnnotatedString(userId)) }
        if (account.password.isNotBlank()) CopyRow("Пароль", account.password) { clip.setText(AnnotatedString(account.password)) }
        if (traffic != null) {
            val used = traffic[0] + traffic[1]
            val total = traffic[2]
            Column(Modifier.padding(top = 8.dp).fillMaxWidth().tile().padding(14.dp)) {
                Text("Трафик", color = BD.muted, fontSize = 12.sp)
                Text(if (total > 0) "${formatBytes(used)} из ${formatBytes(total)}" else formatBytes(used),
                    color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                if (total > 0) LinearProgressIndicator(
                    { (used.toFloat() / total).coerceIn(0f, 1f) },
                    Modifier.padding(top = 10.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(6.dp)),
                    color = BD.ember, trackColor = Color.White.copy(alpha = .08f))
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    Column(modifier.tile(RoundedCornerShape(18.dp)).padding(14.dp)) {
        Text(label, color = BD.muted, fontSize = 12.sp)
        Text(value, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun CopyRow(label: String, value: String, copy: () -> Unit) {
    Row(Modifier.padding(bottom = 8.dp).fillMaxWidth().tile(RoundedCornerShape(16.dp))
        .clickable(role = Role.Button, onClick = copy).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = BD.muted, fontSize = 11.sp)
            Text(value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("копировать", color = BD.emberSoft, fontSize = 11.sp)
    }
}
private fun subAge(at: Long): String {
    if (at <= 0L) return "Подписка обновится при открытии"
    val min = ((System.currentTimeMillis() - at) / 60_000L).toInt().coerceAtLeast(0)
    val whenText = when {
        min < 1 -> "только что"
        min < 60 -> "$min мин назад"
        else -> "${min / 60} ч назад"
    }
    return "Обновлено · $whenText"
}

/* ───────────── настройки и приложения ───────────── */

@Composable
private fun SettingsScreen(vm: MainViewModel, openWhite: () -> Unit, openBypass: () -> Unit, back: () -> Unit) {
    val net by vm.net.collectAsState()
    val route by vm.route.collectAsState()
    val white by vm.whitelist.collectAsState()
    val bypass by vm.bypass.collectAsState()
    val status by VpnState.status.collectAsState()
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundHit(R.drawable.ic_back, "Назад", true, back)
            Text("Настройки", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(start = 8.dp))
        }
        Text("Сеть", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        Segmented(listOf("auto" to "Авто", "lte" to "LTE", "wifi" to "Wi‑Fi"), net) { vm.setNet(it) }
        Text(when (net) {
            "lte" -> "LTE: MTU 1280, QUIC выключен."
            "wifi" -> "Wi‑Fi: MTU 1420, QUIC не режется."
            else -> "Профиль сам смотрит, LTE это или Wi‑Fi."
        }, color = BD.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
        Text("Маршрут", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        RouteOption("all", "Весь трафик", "Кроме списка «мимо туннеля»", route) { vm.setRoute("all") }
        RouteOption("whitelist", "White list", "Только отмеченные · ${white.size}", route) { vm.setRoute("whitelist") }
        RouteOption("ru", "Обход сайтов РФ", "Яндекс, VK, Mail, Avito, .ru — с телефона", route) { vm.setRoute("ru") }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassLink("White list", "${white.size}", Modifier.weight(1f), openWhite)
            GlassLink("Мимо туннеля", "${bypass.size}", Modifier.weight(1f), openBypass)
        }
        Text("Применится при следующем подключении." + if (status == Status.ON) " Переподключись." else "",
            color = BD.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp))
    }
}

@Composable
private fun Segmented(options: List<Pair<String, String>>, current: String, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().tile(RoundedCornerShape(16.dp)).padding(4.dp)) {
        options.forEach { (id, label) ->
            val on = id == current
            Box(Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(12.dp))
                .background(if (on) BD.ember else Color.Transparent)
                .clickable(role = Role.Button) { onPick(id) }, Alignment.Center) {
                Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun RouteOption(id: String, title: String, sub: String, current: String, pick: () -> Unit) {
    val on = id == current
    Row(Modifier.padding(bottom = 8.dp).fillMaxWidth().tile(RoundedCornerShape(16.dp))
        .then(if (on) Modifier.border(1.dp, BD.ember, RoundedCornerShape(16.dp)) else Modifier)
        .selectable(on, role = Role.RadioButton, onClick = pick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = BD.muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun GlassLink(title: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.tile(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick).padding(14.dp)) {
        Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = BD.emberSoft, fontSize = 12.sp)
    }
}

@Composable
private fun AppPicker(vm: MainViewModel, white: Boolean, back: () -> Unit) {
    val apps by vm.apps.collectAsState()
    val whiteSet by vm.whitelist.collectAsState()
    val bypass by vm.bypass.collectAsState()
    val picked = if (white) whiteSet else bypass
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.loadApps() }
    val shown = remember(apps, query) { if (query.isBlank()) apps else apps.filter { it.label.contains(query.trim(), true) } }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundHit(R.drawable.ic_back, "Назад", true, back)
            Text(if (white) "White list" else "Отдельные приложения", color = Color.White, fontSize = 20.sp,
                fontWeight = FontWeight.Black, modifier = Modifier.padding(start = 8.dp))
        }
        Text(if (white) "Только эти приложения идут через BlackDemon."
        else "Отмеченные ходят мимо туннеля. Остальные — через VPN.",
            color = BD.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.padding(top = 12.dp).fillMaxWidth().height(46.dp).tile(RoundedCornerShape(14.dp)).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(18.dp), tint = BD.muted)
            Box(Modifier.weight(1f).padding(start = 8.dp)) {
                if (query.isEmpty()) Text("Найти", color = BD.muted)
                BasicTextField(query, { query = it }, singleLine = true, cursorBrush = SolidColor(BD.ember),
                    textStyle = TextStyle(color = BD.text, fontSize = 15.sp), modifier = Modifier.fillMaxWidth())
            }
        }
        if (apps.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { CircularProgressIndicator(color = BD.ember) }
        else LazyColumn(Modifier.weight(1f).padding(top = 10.dp)) {
            items(shown, key = { it.pkg }) { a ->
                val on = a.pkg in picked
                Row(Modifier.fillMaxWidth().heightIn(min = 58.dp)
                    .toggleable(on, role = Role.Switch) { if (white) vm.toggleWhitelist(a.pkg) else vm.toggleBypass(a.pkg) },
                    verticalAlignment = Alignment.CenterVertically) {
                    if (a.icon != null) Image(a.icon, null, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
                    else Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF2A2626)), Alignment.Center) {
                        Text(a.label.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Text(a.label, color = Color.White, fontSize = 15.sp, maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                    Switch(on, null, colors = SwitchDefaults.colors(
                        checkedTrackColor = BD.ember, checkedThumbColor = Color.White, checkedBorderColor = BD.ember,
                        uncheckedTrackColor = Color.White.copy(alpha = .16f), uncheckedThumbColor = Color.White,
                        uncheckedBorderColor = Color.Transparent))
                }
            }
        }
    }
}
