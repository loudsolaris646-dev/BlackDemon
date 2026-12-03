package online.blackdemon.app.ui

import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material.icons.outlined.Language
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.UiState
import online.blackdemon.app.core.groupFlag
import online.blackdemon.app.core.groupTitle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(s: UiState, vm: AppViewModel, open: (Screen) -> Unit) {
    var showCountries by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.connected) { while (s.connected) { now = System.currentTimeMillis(); delay(1000) } }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        // ── шапка: маска + BLACKDEMON слева, разделы справа
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(online.blackdemon.app.R.drawable.ic_launcher_fg), null,
                Modifier.size(44.dp),
            )
            Text(BrandName, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp,
                maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
            Row(Modifier.glass(RoundedCornerShape(22.dp)), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { open(Screen.NOTICES) }, Modifier.size(40.dp)) {
                    BadgedBox(badge = { if (s.unread > 0) Badge(containerColor = BDColors.Red, contentColor = Color.White) { Text("${s.unread}") } }) {
                        Icon(Icons.Outlined.NotificationsNone, "Уведомления", Modifier.size(21.dp), tint = Color.White)
                    }
                }
                IconButton(onClick = { open(Screen.ACCOUNT) }, Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.AccountCircle, "Кабинет", Modifier.size(21.dp), tint = Color.White)
                }
                IconButton(onClick = { open(Screen.SETTINGS) }, Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.Settings, "Настройки", Modifier.size(21.dp), tint = Color.White)
                }
            }
        }
        s.update?.let { u -> UpdateBanner(u.versionName, u.changelog, s.updateProgress) { vm.installUpdate() } }
        s.error?.let { ErrorBanner(it) { vm.dismissError() } }

        // ── статус, заголовок и кнопка
        Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            StatusPill(s.status)
            Spacer(Modifier.height(14.dp))
            Text(
                when (s.status) { "connected" -> "Ты невидим."; "connecting" -> "Пробиваем путь…"; else -> "Ты на виду." },
                fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                when (s.status) {
                    "connected" -> "Блокировка? Не смеши."
                    "connecting" -> "Демон ищет самый быстрый круг"
                    else -> "Нажми — и исчезни"
                },
                color = if (s.connected) BDColors.EmberSoft else BDColors.Text2, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            )
            Spacer(Modifier.height(6.dp))
            PowerButton(s.status) { vm.toggle() }
        }
        if (s.whitelistMode && s.connected) {
            Hint(Icons.Outlined.Shield, "Белые списки оператора — работаем через защищённый мост")
            Spacer(Modifier.height(10.dp))
        }

        // ── статистика: всегда на месте, без подключения — прочерки
        CompactStats(s, now)

        // ── внизу: слева круг, справа приложения без VPN
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val idx = s.groups.indexOf(s.selected)
            Row(
                Modifier.weight(1f).height(60.dp).glass(RoundedCornerShape(20.dp))
                    .clickable(onClickLabel = "Выбрать круг") { vm.measure(); vm.refreshNodes(); showCountries = true }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(BDColors.Red.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    if (s.selected.isEmpty()) Text("?", color = BDColors.Red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    else Text(groupFlag(s.selected), fontSize = 18.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        (if (idx >= 0) "Круг ${roman(idx + 1)}" else "Круг") + if (s.pinned) " · вручную" else " · авто",
                        color = BDColors.Text2, fontSize = 11.sp, maxLines = 1,
                    )
                    Text(if (s.selected.isEmpty()) "Выбрать" else groupTitle(s.selected), color = Color.White,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = BDColors.Text2)
            }
            Box(
                Modifier.size(60.dp).glass(RoundedCornerShape(20.dp)).clickable(onClickLabel = "Приложения без VPN") { open(Screen.APPS) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Apps, "Приложения без VPN", Modifier.size(24.dp), tint = Color.White)
                val n = s.routing.bypassApps.size
                if (n > 0) Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp).clip(CircleShape).background(BDColors.Red),
                    contentAlignment = Alignment.Center,
                ) { Text(if (n > 99) "99" else "$n", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
            }
        }

        // ── ранг (подписка): по нажатию — тарифы
        RankLine(s) { open(Screen.PLANS) }
    }

    if (showCountries) {
        ModalBottomSheet(
            onDismissRequest = { showCountries = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
            containerColor = BDColors.Sheet,
        ) { CountriesSheet(s, vm) { showCountries = false } }
    }
}

/** Плашка статуса: «Защищено» горит, «Не защищено» тусклая. */
@Composable
private fun StatusPill(status: String) {
    val (text, c) = when (status) {
        "connected" -> "Защищено" to BDColors.Red
        "connecting" -> "Подключение" to BDColors.Yellow
        else -> "Не защищено" to BDColors.Text2
    }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.12f))
            .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(8.dp))
        Text(text, color = if (status == "connected") BDColors.EmberSoft else Color(0xFFB9B1AB), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Строка ранга внизу: статус подписки, нажатие — тарифы. */
@Composable
private fun RankLine(s: UiState, onClick: () -> Unit) {
    val a = s.account
    val days = a?.daysLeft ?: s.subInfo.expireMs?.let { ((it - System.currentTimeMillis()) / 86_400_000).toInt() }
    val active = (a?.active ?: true) && (days == null || days >= 0)
    Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (active) BDColors.Green else BDColors.Danger))
            Spacer(Modifier.width(7.dp))
            Text(
                when { !active -> "Ранг истёк · продлить"; days != null -> "Ранг активен · ещё $days дн."; else -> "Ранг активен" },
                color = BDColors.Text2, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            )
        }
    }
}

/** Компактная статистика: загрузка, пинг, онлайн (как в макете). */
@Composable
private fun CompactStats(s: UiState, now: Long) {
    val ping = s.pings[s.selected]   // живой пинг виден и до подключения — сразу понятно, жив ли круг
    Row(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiniStat(Modifier.weight(1f), "Загрузка", if (s.connected) fmtSpeed(s.speedDown) else "—", Color.White)
        StatDivider()
        MiniStat(Modifier.weight(1f), "Пинг", ping?.let { "$it мс" } ?: "—", ping?.let { pingColor(it) } ?: Color.White)
        StatDivider()
        MiniStat(Modifier.weight(1f), "В сети",
            if (s.connected && s.connectedAt != null) elapsed(now - s.connectedAt) else "—", Color.White)
    }
}

@Composable
private fun MiniStat(m: Modifier, label: String, value: String, color: Color) {
    Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label.uppercase(), color = BDColors.Text2, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun BottomTile(m: Modifier, lead: @Composable () -> Unit, title: String, sub: String, onClick: () -> Unit) {
    Row(
        m.height(72.dp).glass(RoundedCornerShape(24.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        lead()
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = BDColors.Text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Выезжающая панель после подключения: скорость, пинг, пользователи онлайн на сервере. */
@Composable
private fun StatsPanel(s: UiState) {
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp), strong = true)) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x55FFFFFF)))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp)) {
            Stat(Modifier.weight(1f), Icons.Rounded.ArrowDownward, BDColors.Green, fmtSpeed(s.speedDown), "↑ " + fmtSpeed(s.speedUp))
            StatDivider()
            val ping = s.pings[s.selected]
            Stat(Modifier.weight(1f), Icons.Outlined.Speed, ping?.let { pingColor(it) } ?: BDColors.Text2, ping?.let { "$it мс" } ?: "—", "пинг")
            StatDivider()
            Stat(Modifier.weight(1f), Icons.Outlined.People, BDColors.Gold, onlineOf(s, s.selected)?.toString() ?: "—", "онлайн")
        }
        Box(Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 14.dp)) {
            Sparkline(s.downHistory.ifEmpty { List(20) { 0L } }, BDColors.Gold, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun Stat(m: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, value: String, label: String) {
    Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        AnimatedContent(value, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "v") {
            Text(it, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
        }
        Text(label, color = BDColors.Text2, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun StatDivider() = Box(Modifier.width(1.dp).height(34.dp).background(Color(0x1FFFFFFF)))

@Composable
private fun ErrorBanner(text: String, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp))
            .background(BDColors.Danger.copy(alpha = 0.14f)).padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, tint = BDColors.Danger, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = BDColors.Danger, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Закрыть", tint = BDColors.Text2, modifier = Modifier.size(18.dp)) }
    }
}


fun fmtSpeed(bps: Long): String = when {
    bps < 1024 * 1024 -> "%.1f КБ/с".format(bps / 1024.0)
    else -> "%.1f МБ/с".format(bps / 1_048_576.0)
}

fun onlineOf(s: UiState, g: String): Int? =
    s.nodeStats[if (g == "wl") "WL" else g.removePrefix("c-")]?.online

@Composable
private fun OnlineLine(n: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.People, null, Modifier.size(13.dp), tint = BDColors.Text2)
        Spacer(Modifier.width(4.dp))
        Text("$n онлайн", color = BDColors.Text2, fontSize = 12.sp)
    }
}

private fun elapsed(ms: Long): String {
    val t = ms / 1000
    return "%02d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60)
}


@Composable
private fun UpdateBanner(version: String, changelog: String, progress: Float?, onUpdate: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(BDColors.Glow).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.SystemUpdate, null, tint = BDColors.OnGold)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Доступна версия $version", fontWeight = FontWeight.Bold, color = BDColors.OnGold)
            if (changelog.isNotEmpty()) Text(changelog, maxLines = 2, overflow = TextOverflow.Ellipsis, color = BDColors.OnGold)
            progress?.let {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { it }, color = BDColors.OnGold, trackColor = BDColors.OnGold.copy(alpha = 0.25f), modifier = Modifier.fillMaxWidth())
            }
        }
        if (progress == null) TextButton(onClick = onUpdate) { Text("Обновить", color = BDColors.OnGold) }
    }
}

/** Страны из подписки: живой пинг, онлайн и доступность из панели. Лучшая выбирается сама. */
@Composable
fun CountriesSheet(s: UiState, vm: AppViewModel, close: () -> Unit) {
    val groups = s.groups.sortedBy { g ->
        val ok = s.nodeStats[if (g == "wl") "WL" else g.removePrefix("c-")]?.available != false && (!s.pings.containsKey(g) || s.pings[g] != null)
        if (ok) (s.pings[g] ?: 99_999) else 999_999
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Круги", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 4.dp))
            if (s.pinned) TextButton(onClick = { vm.unpin() }) {
                Icon(Icons.Rounded.Bolt, null, tint = BDColors.Orange); Text("Вернуть лучшую", color = BDColors.Orange)
            }
        }
        Text(
            if (s.pinned) "Круг закреплён. Если он станет недоступен, демон переключится сам."
            else "Демон сам выбирает самый быстрый доступный круг.",
            color = BDColors.Text2, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
        )
        LazyColumn(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(groups, key = { it }) { g ->
                val sel = g == s.selected
                val stat = s.nodeStats[if (g == "wl") "WL" else g.removePrefix("c-")]
                val ok = stat?.available != false && (!s.pings.containsKey(g) || s.pings[g] != null)
                val sub = listOfNotNull(
                    if (!ok) "недоступна" else null,
                    stat?.let { "${it.online} онлайн" },
                    if (g == s.best && ok) "лучший пинг" else null,
                    if (g == "wl") "для ограниченного моб. интернета" else null,
                ).joinToString(" · ")
                Row(
                    Modifier.fillMaxWidth().alpha(if (ok) 1f else 0.5f).clip(RoundedCornerShape(16.dp))
                        .background(if (sel) BDColors.CardHi else Color.Transparent)
                        .border(1.2.dp, if (sel) BDColors.Red else Color.Transparent, RoundedCornerShape(16.dp))
                        .clickable(enabled = ok) { close(); vm.chooseCountry(g) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(groupFlag(g), fontSize = 26.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${roman(s.groups.indexOf(g) + 1)} · ${groupTitle(g)}", fontWeight = FontWeight.SemiBold)
                        if (sub.isNotEmpty()) Text(sub, color = BDColors.Text2, fontSize = 12.sp)
                    }
                    PingLive(s.pings[g], measured = s.pings.containsKey(g), bars = true)
                }
            }
        }
    }
}
