package online.blackdemon.app.ui

import androidx.compose.foundation.background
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
        // ── верхняя панель
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("BlackDemon", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            IconButton(onClick = { open(Screen.NOTICES) }) {
                BadgedBox(badge = { if (s.unread > 0) Badge(containerColor = BDColors.Red) { Text("${s.unread}") } }) {
                    Icon(Icons.Outlined.NotificationsNone, "Уведомления")
                }
            }
            IconButton(onClick = { open(Screen.SETTINGS) }) { Icon(Icons.Rounded.Tune, "Настройки") }
        }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            s.update?.let { u -> UpdateBanner(u.versionName, u.changelog, s.updateProgress) { vm.installUpdate() } }
            s.error?.let { ErrorBanner(it) { vm.dismissError() } }

            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PowerButton(s.status) { vm.toggle() } }
            Spacer(Modifier.height(12.dp))
            Text(
                when (s.status) { "connected" -> "Защищено"; "connecting" -> "Подключение…"; else -> "Не подключено" },
                fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (s.connected) Color.White else BDColors.Text2,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Text(
                when {
                    s.connected && s.connectedAt != null -> elapsed(now - s.connectedAt)
                    s.status == "connecting" -> "Подбираем лучший сервер"
                    else -> "Нажмите, чтобы подключиться"
                },
                color = BDColors.Text2, modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(24.dp))

            // ── выбранная страна (выбирается автоматически)
            BDCard(Modifier.fillMaxWidth(), onClick = { vm.measure(); vm.refreshNodes(); showCountries = true }) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (s.selected.isEmpty()) "🌐" else groupFlag(s.selected), fontSize = 28.sp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (s.pinned) "Выбрано вами" else "Лучший пинг", color = BDColors.Text2, fontSize = 12.sp, maxLines = 1)
                        Text(
                            if (s.selected.isEmpty()) "Выбираем страну…" else groupTitle(s.selected),
                            fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        onlineOf(s, s.selected)?.let { OnlineLine(it) }
                    }
                    PingLive(s.pings[s.selected], measured = s.pings.containsKey(s.selected))
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.ChevronRight, null, tint = BDColors.Text2)
                }
            }
            Spacer(Modifier.height(12.dp))
            InfoRow(s) { open(Screen.ACCOUNT) }
            if (s.whitelistMode && s.connected) {
                Spacer(Modifier.height(12.dp))
                Hint(Icons.Outlined.Shield, "Обнаружены белые списки оператора — работаем через защищённый мост")
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showCountries) {
        ModalBottomSheet(
            onDismissRequest = { showCountries = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
            containerColor = BDColors.Card,
        ) { CountriesSheet(s, vm) { showCountries = false } }
    }
}

@Composable
private fun ErrorBanner(text: String, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp))
            .background(BDColors.Orange.copy(alpha = 0.12f)).padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, tint = BDColors.Orange, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = BDColors.Orange, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Закрыть", tint = BDColors.Text2, modifier = Modifier.size(18.dp)) }
    }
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
        Icon(Icons.Outlined.SystemUpdate, null, tint = Color.White)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Доступна версия $version", fontWeight = FontWeight.Bold, color = Color.White)
            if (changelog.isNotEmpty()) Text(changelog, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White)
            progress?.let {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { it }, color = Color.White, trackColor = Color.White.copy(alpha = 0.3f), modifier = Modifier.fillMaxWidth())
            }
        }
        if (progress == null) TextButton(onClick = onUpdate) { Text("Обновить", color = Color.White) }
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
