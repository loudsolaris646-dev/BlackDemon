package online.blackdemon.app.ui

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

    Column(Modifier.fillMaxSize()) {
        // ── верхняя панель: уведомления слева, статус подписки (PRO) справа
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { open(Screen.NOTICES) }) {
                BadgedBox(badge = { if (s.unread > 0) Badge(containerColor = BDColors.Gold, contentColor = BDColors.OnGold) { Text("${s.unread}") } }) {
                    Icon(Icons.Outlined.NotificationsNone, "Уведомления")
                }
            }
            Spacer(Modifier.weight(1f))
            ProBadge(s) { open(Screen.PLANS) }
            Spacer(Modifier.width(8.dp))
        }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            s.update?.let { u -> UpdateBanner(u.versionName, u.changelog, s.updateProgress) { vm.installUpdate() } }
            s.error?.let { ErrorBanner(it) { vm.dismissError() } }

            Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) { Wordmark() }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PowerButton(s.status) { vm.toggle() } }
            Text(
                when (s.status) { "connected" -> "Защищено"; "connecting" -> "Подключение…"; else -> "Не подключено" },
                fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (s.connected) Color.White else Color(0xFFE6E6EC),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Text(
                when {
                    s.connected && s.connectedAt != null -> "Ваш IP скрыт · " + elapsed(now - s.connectedAt)
                    s.status == "connecting" -> "Подбираем лучший сервер"
                    else -> "Нажмите, чтобы подключиться"
                },
                color = if (s.connected) BDColors.Neon else BDColors.Text2, fontSize = 14.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(20.dp))

            // ── сервер (выбирается автоматически, можно сменить)
            BDCard(Modifier.fillMaxWidth(), onClick = { vm.measure(); vm.refreshNodes(); showCountries = true }) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).clip(HexShape).background(BDColors.Neon.copy(alpha = 0.12f))
                            .border(1.4.dp, BDColors.Neon.copy(alpha = 0.8f), HexShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (s.selected.isEmpty()) Icon(Icons.Outlined.Language, null, tint = BDColors.Neon)
                        else Text(groupFlag(s.selected), fontSize = 24.sp)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (s.selected.isEmpty()) "Выбрать сервер" else groupTitle(s.selected),
                            fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            listOfNotNull(
                                if (s.pinned) "Выбран вами" else "Лучший сервер",
                                onlineOf(s, s.selected)?.let { "$it онлайн" },
                            ).joinToString(" · "),
                            color = BDColors.Text2, fontSize = 12.sp, maxLines = 1,
                        )
                    }
                    PingLive(s.pings[s.selected], measured = s.pings.containsKey(s.selected))
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.ChevronRight, null, tint = BDColors.Neon)
                }
            }
            Spacer(Modifier.height(12.dp))
            SpeedCard(s)
            if (s.whitelistMode && s.connected) {
                Spacer(Modifier.height(12.dp))
                Hint(Icons.Outlined.Shield, "Обнаружены белые списки оператора — работаем через защищённый мост")
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showCountries) {
        ModalBottomSheet(
            onDismissRequest = { showCountries = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
            containerColor = BDColors.Sheet,
        ) { CountriesSheet(s, vm) { showCountries = false } }
    }
}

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

/** Значок подписки в углу: PRO и сколько дней осталось; нажатие — тарифы. */
@Composable
private fun ProBadge(s: UiState, onClick: () -> Unit) {
    val a = s.account
    val days = a?.daysLeft ?: s.subInfo.expireMs?.let { ((it - System.currentTimeMillis()) / 86_400_000).toInt() }
    val active = (a?.active ?: true) && (days == null || days >= 0)
    Row(
        Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xCC0E0B0D))
            .border(1.2.dp, if (active) BDColors.Neon else BDColors.Text2, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.WorkspacePremium, null, tint = if (active) BDColors.Neon else BDColors.Text2, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            when { !active -> "Продлить"; days != null -> "PRO · $days дн."; else -> "PRO" },
            color = if (active) Color.White else BDColors.Text2, fontWeight = FontWeight.Bold, fontSize = 13.sp,
        )
    }
}

/** Скорость скачивания и загрузки с графиком. */
@Composable
private fun SpeedCard(s: UiState) {
    BDCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(top = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                SpeedValue(Icons.Rounded.ArrowDownward, "Скачивание", s.speedDown, BDColors.Green, Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(40.dp).background(Color(0x22FFFFFF)))
                SpeedValue(Icons.Rounded.ArrowUpward, "Загрузка", s.speedUp, BDColors.Neon, Modifier.weight(1f).padding(start = 16.dp))
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(46.dp)) {
                val hist = s.downHistory.ifEmpty { List(20) { 0L } }
                Sparkline(s.upHistory, BDColors.Orange.copy(alpha = 0.7f), Modifier.fillMaxSize())
                Sparkline(hist, BDColors.Neon, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun SpeedValue(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, bps: Long, color: Color, m: Modifier) {
    Row(m, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(fmtSpeed(bps), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(label, color = BDColors.Text2, fontSize = 12.sp)
        }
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
private fun InfoRow(s: UiState, onClick: () -> Unit) {
    val a = s.account
    val days = a?.daysLeft ?: s.subInfo.expireMs?.let { ((it - System.currentTimeMillis()) / 86_400_000).toInt() }
    val used = a?.usedBytes ?: s.subInfo.used
    val limit = a?.limitBytes ?: s.subInfo.total
    val inactive = a != null && !a.active
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MiniCard(
            Modifier.weight(1f), Icons.Outlined.EventAvailable, "Подписка",
            when { inactive -> "неактивна"; days == null -> "—"; days < 0 -> "истекла"; else -> "$days дн." },
            if (inactive || (days != null && days < 3)) BDColors.Orange else null, onClick,
        )
        MiniCard(
            Modifier.weight(1f), Icons.Outlined.DataUsage, "Трафик",
            if (limit == 0L) "${fmtBytes(used)} · ∞" else "${fmtBytes(used)} / ${fmtBytes(limit)}", null, onClick,
        )
    }
}

@Composable
private fun MiniCard(m: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, color: Color?, onClick: () -> Unit) {
    BDCard(m, onClick = onClick) {
        Column(Modifier.padding(16.dp)) {
            Icon(icon, null, tint = color ?: BDColors.Red)
            Spacer(Modifier.height(10.dp))
            Text(label, color = BDColors.Text2, fontSize = 12.sp)
            Text(value, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = color ?: Color.White)
        }
    }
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
            Text("Страны", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 4.dp))
            if (s.pinned) TextButton(onClick = { vm.unpin() }) {
                Icon(Icons.Rounded.Bolt, null, tint = BDColors.Orange); Text("Вернуть лучшую", color = BDColors.Orange)
            }
        }
        Text(
            if (s.pinned) "Страна закреплена. Если она станет недоступна, приложение переключится само."
            else "Приложение само подключается к самой быстрой доступной стране.",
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
                        Text(groupTitle(g), fontWeight = FontWeight.SemiBold)
                        if (sub.isNotEmpty()) Text(sub, color = BDColors.Text2, fontSize = 12.sp)
                    }
                    PingLive(s.pings[g], measured = s.pings.containsKey(g), bars = true)
                }
            }
        }
    }
}
