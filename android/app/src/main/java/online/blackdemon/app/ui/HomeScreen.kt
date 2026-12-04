package online.blackdemon.app.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.lerp

import androidx.compose.material.icons.outlined.VisibilityOff

import androidx.compose.material.icons.outlined.Bolt

import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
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
import androidx.compose.material.icons.outlined.DarkMode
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
import androidx.compose.ui.draw.drawBehind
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
        Column(Modifier.weight(1f).padding(horizontal = 18.dp)) {
            // ── шапка: маска + BLACKDEMON, справа уведомления
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(online.blackdemon.app.R.drawable.ic_logo), null, Modifier.size(44.dp),
                )
                Text(BrandName, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black, letterSpacing = 5.sp,
                    maxLines = 1, softWrap = false, modifier = Modifier.weight(1f).padding(start = 4.dp))
                Box(
                    Modifier.size(44.dp).glass(CircleShape).clickable(onClickLabel = "Уведомления") { open(Screen.NOTICES) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.NotificationsNone, "Уведомления", Modifier.size(21.dp), tint = BDColors.Gold)
                    if (s.unread > 0) Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(8.dp).clip(CircleShape).background(BDColors.Eye))
                }
            }
            s.update?.let { u -> UpdateBanner(u.versionName, u.changelog, s.updateProgress) { vm.installUpdate() } }
            s.error?.let { ErrorBanner(it) { vm.dismissError() } }

            val live = s.status != "stopped"
            val acc = s.account
            val expired = (acc != null && !acc.active) || s.subInfo.expired
            // Пока ты на виду — ничего лишнего: только логотип, солнце и подсказка.
            // Подписка истекла — карточку ранга показываем всегда, это главное действие.
            androidx.compose.animation.AnimatedVisibility(live || expired,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()) {
                RankCard(s) { open(Screen.PLANS) }
            }
            androidx.compose.animation.AnimatedVisibility(live,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()) {
                Column {
                    StatCards(s)
                    Text(
                        if (s.connected && s.connectedAt != null) elapsed(now - s.connectedAt) else "00:00:00",
                        color = if (s.connected) Color.White else Color(0x66FFFFFF), fontSize = 42.sp, fontWeight = FontWeight.Light,
                        letterSpacing = 1.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                    Text(
                        when (s.status) {
                            "connected" -> "Ты в тени" + (if (s.selected.isEmpty()) "" else " · Портал " + groupTitle(s.selected)) +
                                (onlineOf(s, s.selected)?.let { " · в тени $it" } ?: "")
                            else -> "Тень наползает…"
                        },
                        color = if (s.connected) BDColors.Gold else BDColors.Text2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, modifier = Modifier.fillMaxWidth(),
                    )
                    ProtectionLayers(s.connected, s.netKind == online.blackdemon.app.data.NetKind.MOBILE)
                    if (s.whitelistMode && s.connected) {
                        Spacer(Modifier.height(6.dp))
                        Hint(Icons.Outlined.Shield, "Белые списки оператора — работаем через защищённый мост")
                    }
                }
            }

            // ── кнопка-затмение
            GlobePower(s.status, { vm.toggle() }, Modifier.weight(1f).fillMaxWidth())
            androidx.compose.animation.AnimatedVisibility(!live,
                enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
                Column(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Ты на виду", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    Text("Коснись солнца, чтобы уйти в тень", color = BDColors.Text2, fontSize = 13.sp)
                }
            }
        }

        // ── гнёзда — появляются вместе с подключением
        androidx.compose.animation.AnimatedVisibility(s.connected,
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()) {
            CirclesRow(s) { g -> vm.chooseCountry(g) }
        }

        // ── нижнее меню
        BottomNav(
            onCircles = { vm.measure(); vm.refreshNodes(); showCountries = true },
            onApps = { open(Screen.APPS) },
            onProfile = { open(Screen.SETTINGS) },
        )
    }

    if (showCountries) {
        ModalBottomSheet(
            onDismissRequest = { showCountries = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
            containerColor = BDColors.Sheet,
        ) { Compact { CountriesSheet(s, vm) { showCountries = false } } }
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

/** Карточка ранга: дни до окончания, полоска срока, «Продлить». */
@Composable
private fun RankCard(s: UiState, onRenew: () -> Unit) {
    val a = s.account
    val days = a?.daysLeft ?: s.subInfo.expireMs?.let { ((it - System.currentTimeMillis()) / 86_400_000).toInt() }
    val active = (a?.active ?: true) && (days == null || days >= 0)
    val frac = if (days == null) 1f else (days / 30f).coerceIn(0.03f, 1f)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).glass(RoundedCornerShape(26.dp)).padding(horizontal = 16.dp, vertical = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(a?.tariff?.let { "Ранг: $it" } ?: if (active) "Ранг: Тень" else "Тень рассеялась", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when { !active -> "Продли, чтобы снова уйти в тень"; days != null -> "в тени ещё ${daysWord(days)}"; else -> "без ограничения по сроку" },
                    color = BDColors.Text2, fontSize = 12.sp,
                )
            }
            Box(
                Modifier.liquidPill().clickable(onClick = onRenew)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) { Text("Продлить", color = BDColors.OnGold, fontSize = 12.sp, fontWeight = FontWeight.Black) }
        }
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(7.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x14FFFFFF))) {
            // осиные полосы
            Box(Modifier.fillMaxWidth(frac).height(7.dp).clip(RoundedCornerShape(3.dp)).drawBehind {
                drawRect(BDColors.Stripe2)
                val w = 6.dp.toPx(); var x = -size.height
                while (x < size.width) {
                    drawPath(androidx.compose.ui.graphics.Path().apply {
                        moveTo(x, size.height); lineTo(x + w, size.height); lineTo(x + w + size.height, 0f); lineTo(x + size.height, 0f); close()
                    }, BDColors.Red)
                    x += w * 1.8f
                }
            })
        }
    }
}

private fun daysWord(n: Int): String {
    val m10 = n % 10; val m100 = n % 100
    val w = when { m10 == 1 && m100 != 11 -> "день"; m10 in 2..4 && m100 !in 12..14 -> "дня"; else -> "дней" }
    return "$n $w"
}

/** Три карточки: загрузка, отдача, пинг. */
@Composable
private fun StatCards(s: UiState) {
    val ping = s.pings[s.selected]
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatCard(Modifier.weight(1f), if (s.connected) fmtSpeed(s.speedDown) else "—", "Загрузка", Icons.Rounded.ArrowDownward, BDColors.Green, Color.White)
        StatCard(Modifier.weight(1f), if (s.connected) fmtSpeed(s.speedUp) else "—", "Отдача", Icons.Rounded.ArrowUpward, BDColors.EmberSoft, Color.White)
        StatCard(Modifier.weight(1f), ping?.let { "$it мс" } ?: "—", "Пинг", Icons.Outlined.Speed, Color.White, ping?.let { pingColor(it) } ?: Color.White)
    }
}

@Composable
private fun StatCard(m: Modifier, value: String, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, iconTint: Color, valueColor: Color) {
    Column(m.glass(RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(value, color = valueColor, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
            Box(Modifier.size(22.dp).border(1.dp, Color(0x29FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(12.dp), tint = iconTint)
            }
        }
        Text(label, color = BDColors.Text2, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Карусель кругов: флаг, страна, пинг и онлайн. Активный подсвечен. */
@Composable
private fun CirclesRow(s: UiState, choose: (String) -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(s.groups.size) { i ->
            val g = s.groups[i]
            val sel = g == s.selected
            val ping = s.pings[g]
            val ok = isUp(s, g)
            Column(
                Modifier.width(118.dp).alpha(if (ok) 1f else 0.45f)
                    .glass(RoundedCornerShape(18.dp), strong = sel)
                    .then(if (sel) Modifier.border(1.2.dp, BDColors.Red.copy(alpha = 0.85f), RoundedCornerShape(18.dp)) else Modifier)
                    .clickable(enabled = ok) { choose(g) }
                    .padding(horizontal = 11.dp, vertical = 8.dp),
            ) {
                Text(if (g == "wl") "МОСТ" else "ПОРТАЛ ${roman(i + 1)}", color = if (sel) BDColors.OnGold else BDColors.Gold, fontSize = 8.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (sel) BDColors.Red else BDColors.Red.copy(alpha = 0.18f)).padding(horizontal = 7.dp, vertical = 2.dp))
                Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (g != "wl") { Text(groupFlag(g), fontSize = 12.sp); Spacer(Modifier.width(4.dp)) }
                    Text(if (g == "wl") "Мост" else groupTitle(g), color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    val c = if (!ok) BDColors.Text2 else pingColor(ping)
                    Box(Modifier.size(6.dp).clip(CircleShape).background(c))
                    Spacer(Modifier.width(5.dp))
                    val online = onlineOf(s, g)
                    Text(
                        if (!ok) "недоступен" else ping?.let { "$it мс" } ?: "…",
                        color = c, fontSize = 10.5.sp, maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun isUp(s: UiState, g: String): Boolean =
    s.nodeStats[if (g == "wl") "WL" else g.removePrefix("c-")]?.available != false && (!s.pings.containsKey(g) || s.pings[g] != null)

/** Нижнее меню: компактная «таблетка» по центру, активный пункт — с подсветкой. */
@Composable
private fun BottomNav(onCircles: () -> Unit, onApps: () -> Unit, onProfile: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(56.dp).glass(RoundedCornerShape(28.dp), strong = true).padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            NavItem(Icons.Outlined.DarkMode, "Тень", true) {}
            NavItem(Icons.Outlined.Language, "Порталы", false, onCircles)
            NavItem(Icons.Outlined.Apps, "Без VPN", false, onApps)
            NavItem(Icons.Outlined.Person, "Профиль", false, onProfile)
        }
    }
}

@Composable
private fun NavItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(40.dp).clip(RoundedCornerShape(20.dp))
            .then(if (active) Modifier.liquidPill() else Modifier)
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = if (active) 14.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, Modifier.size(20.dp), tint = if (active) BDColors.OnGold else BDColors.Text2)
        if (active) {
            Spacer(Modifier.width(6.dp))
            Text(label, color = BDColors.OnGold, fontSize = 13.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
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
    var query by remember { mutableStateOf("") }
    var onlyOk by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(s.selected) }
    fun ok(g: String) = s.nodeStats[if (g == "wl") "WL" else g.removePrefix("c-")]?.available != false && (!s.pings.containsKey(g) || s.pings[g] != null)
    val groups = s.groups
        .filter { query.isBlank() || groupTitle(it).contains(query.trim(), ignoreCase = true) }
        .filter { !onlyOk || ok(it) }
        .sortedBy { g -> if (ok(g)) (s.pings[g] ?: 99_999) else 999_999 }
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text("Серверы", fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
        // поиск
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF120A0C))
                .border(1.dp, Color(0x33FF2B4A), RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = BDColors.Text2)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Поиск серверов…", color = BDColors.Text2, fontSize = 14.sp)
                androidx.compose.foundation.text.BasicTextField(
                    query, { query = it }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(BDColors.Red), modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        // фильтр
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip("Все", !onlyOk) { onlyOk = false }
            FilterChip("Доступные", onlyOk) { onlyOk = true }
            if (s.pinned) FilterChip("⚡ Автовыбор", false) { close(); vm.unpin() }
        }
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp, bottom = 8.dp)) {
            items(groups, key = { it }) { g ->
                val sel = g == pick
                val good = ok(g)
                val stat = s.nodeStats[if (g == "wl") "WL" else g.removePrefix("c-")]
                Box {
                    Row(
                        Modifier.fillMaxWidth().alpha(if (good) 1f else 0.5f).clip(RoundedCornerShape(18.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFF140A0D), if (sel) Color(0xFF2A0A12) else Color(0xFF0C0809))))
                            .border(if (sel) 1.5.dp else 1.dp, if (sel) BDColors.Red else Color(0x26FF2B4A), RoundedCornerShape(18.dp))
                            .clickable(enabled = good) { pick = g }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(width = 40.dp, height = 30.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1416)),
                            contentAlignment = Alignment.Center) { Text(groupFlag(g), fontSize = 22.sp) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(groupTitle(g), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                            Text(
                                when { !good -> "недоступна"; g == "wl" -> "для белых списков"; else -> stat?.let { "${it.online} онлайн" } ?: "" },
                                color = BDColors.Text2, fontSize = 12.sp,
                            )
                        }
                        SignalBars(s.pings[g])
                        Text(s.pings[g]?.let { " $it ms" } ?: " — ms", color = Color.White, fontSize = 12.sp)
                        Box(Modifier.padding(horizontal = 10.dp).width(1.dp).height(22.dp).background(Color(0x22FFFFFF)))
                        Box(Modifier.size(22.dp).clip(CircleShape).background(if (sel) BDColors.Red else Color.Transparent)
                            .border(1.5.dp, if (sel) BDColors.Red else BDColors.Text2, CircleShape), contentAlignment = Alignment.Center) {
                            if (sel) Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (g == s.best && good) Text(
                        "Рекомендуемый", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = (-44).dp, y = (-8).dp)
                            .clip(RoundedCornerShape(10.dp)).background(Color(0xFF3A0A14)).border(1.dp, BDColors.Red, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
        // подключиться
        Box(
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 18.dp).height(52.dp).clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF3A0A14), Color(0xFF14070A))))
                .border(1.5.dp, BDColors.Red, RoundedCornerShape(26.dp))
                .clickable { close(); if (pick.isNotEmpty() && pick != s.selected) vm.chooseCountry(pick) else if (!s.connected) vm.toggle() },
            contentAlignment = Alignment.Center,
        ) { Text("Подключиться", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun FilterChip(label: String, sel: Boolean, onClick: () -> Unit) {
    Text(
        label, color = Color.White, fontSize = 13.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(18.dp))
            .background(if (sel) Brush.verticalGradient(listOf(Color(0xFFD1102E), Color(0xFF7A0A1A))) else Brush.verticalGradient(listOf(Color(0xFF140A0D), Color(0xFF0C0809))))
            .border(1.dp, if (sel) BDColors.Red else Color(0x33FF2B4A), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp),
    )
}


/**
 * Слои защиты загораются по очереди после подключения: шифрование → лучший портал → маскировка.
 * Всё выбирается автоматически — пользователь видит только результат.
 */
@Composable
private fun ProtectionLayers(on: Boolean, mobile: Boolean) {
    val layers = listOf(
        Icons.Outlined.Shield to "Шифрование",
        Icons.Outlined.Bolt to if (mobile) "Мобильный режим" else "Лучший портал",
        Icons.Outlined.VisibilityOff to "Маскировка",
    )
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        layers.forEachIndexed { i, (icon, label) ->
            val lit by androidx.compose.animation.core.animateFloatAsState(
                if (on) 1f else 0f,
                androidx.compose.animation.core.tween(450, delayMillis = if (on) 250 + i * 280 else 0),
                label = "layer$i",
            )
            val c = BDColors.Red
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .background(c.copy(alpha = 0.04f + 0.12f * lit))
                    .border(1.dp, c.copy(alpha = 0.15f + 0.45f * lit), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, Modifier.size(13.dp), tint = lerp(BDColors.Text2, BDColors.Neon, lit))
                Spacer(Modifier.width(5.dp))
                Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = lerp(BDColors.Text2, Color.White, lit), maxLines = 1)
            }
        }
    }
}
