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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.UiState
import online.blackdemon.app.core.groupFlag
import online.blackdemon.app.core.groupTitle

/**
 * «Защита» (Secure Shield): понятный статус защиты, настройки безопасности,
 * статистика сессии, монитор серверов и история подключений.
 */
@Composable
fun ProtectScreen(s: UiState, vm: AppViewModel, open: (Screen) -> Unit, back: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.connected) { while (s.connected) { now = System.currentTimeMillis(); delay(1000) } }
    Column(Modifier.fillMaxSize()) {
        TopBar("Защита", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {

            // ── статус щита
            val on = s.connected
            val c = if (on) Color(0xFF2ECC71) else BDColors.Red
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(c.copy(alpha = 0.16f), BDColors.Card)))
                    .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(24.dp)).padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).clip(CircleShape).background(c.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Icon(if (on) BDIcons.ShieldOk else BDIcons.Shield, null, Modifier.size(24.dp), tint = c)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (on) "Вы защищены" else "Защита выключена", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                        Text(
                            if (on) "${groupTitle(s.selected)} · шифрование · DNS в туннеле" else "Нажмите кнопку на главной, чтобы включить",
                            color = BDColors.Text2, fontSize = 12.sp, maxLines = 2,
                        )
                    }
                }
                if (on) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stat("Время", dur(now - (s.connectedAt ?: now)), Modifier.weight(1f))
                        Stat("Загружено", fmtBytes(s.sessionDown), Modifier.weight(1f))
                        Stat("Отправлено", fmtBytes(s.sessionUp), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stat("Загрузка", fmtSpeed(s.speedDown), Modifier.weight(1f))
                        Stat("Отдача", fmtSpeed(s.speedUp), Modifier.weight(1f))
                        Stat("Пинг", s.pings[s.selected]?.let { "$it мс" } ?: "—", Modifier.weight(1f))
                    }
                }
                // ── сеть и автонастройка
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Сеть", s.netProfile.label, Modifier.weight(1f))
                    Stat("Настройка", if (s.mobileBoost) "Авто" else "Базовая", Modifier.weight(1f))
                    Stat("Режим", when {
                        !s.mobileBoost -> "—"
                        s.netProfile.isCellular || s.netProfile == online.blackdemon.app.data.NetProfile.HOTSPOT -> "Обход DPI"
                        s.netProfile == online.blackdemon.app.data.NetProfile.WIFI_WEAK -> "Стабильность"
                        else -> "Скорость"
                    }, Modifier.weight(1f))
                }
            }

            // ── настройки безопасности
            PHeader("Безопасность")
            PGroup {
                PRow(Icons.Outlined.PowerSettingsNew, "Kill Switch", "Без VPN интернет блокируется — включается в системе") { vm.openKillSwitch() }
                PDiv()
                PToggle(Icons.Outlined.Sync, "Автоподключение", "При запуске приложения", s.autoConnect) { vm.setAutoConnect(it) }
                PDiv()
                PRow(Icons.Outlined.Dns, "Защита DNS", "Всегда включена: запросы идут в туннеле, российские — через Яндекс напрямую", null)
                PDiv()
                PToggle(BDIcons.Shield, "Белые списки", if (s.wlAvailable || s.wlForce) "Через сервер bs.blackdemon.online" else "Сервер белых списков недоступен",
                    s.wlForce, enabled = s.wlAvailable || s.wlForce) { vm.setWhitelistForce(it) }
            }

            PHeader("Маршрутизация")
            PGroup {
                PRow(Icons.Outlined.AltRoute, "Умная маршрутизация", s.routing.mode.title.substringBefore(" —")) { open(Screen.ROUTING) }
                PDiv()
                PRow(Icons.Outlined.Apps, "Раздельное туннелирование",
                    if (s.routing.bypassApps.isEmpty()) "все приложения через VPN" else "мимо VPN: ${s.routing.bypassApps.size}") { open(Screen.APPS) }
            }

            PHeader("Производительность")
            PGroup {
                PRow(Icons.Outlined.MonitorHeart, "Монитор серверов", "проверка стран и протоколов в вашей сети") { open(Screen.DIAG) }
                PDiv()
                s.groups.filter { it != "wl" }.forEach { g ->
                    val p = s.pings[g]
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(groupFlag(g), fontSize = 18.sp)
                        Spacer(Modifier.width(10.dp))
                        Text(groupTitle(g), color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        s.nodeStats[g.removePrefix("c-")]?.let { Text("${it.online} онлайн  ", color = BDColors.Text2, fontSize = 12.sp) }
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (p != null) Color(0xFF2ECC71) else BDColors.Red))
                        Text(p?.let { " $it мс" } ?: " нет", color = BDColors.Text2, fontSize = 12.sp)
                    }
                }
            }

            PHeader("История подключений")
            PGroup {
                if (s.history.isEmpty()) Text("Пока пусто — здесь появятся ваши сессии", color = BDColors.Text2, fontSize = 13.sp,
                    modifier = Modifier.padding(14.dp))
                s.history.take(10).forEachIndexed { i, h ->
                    if (i > 0) PDiv()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.History, null, Modifier.size(16.dp), tint = BDColors.Text2)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${groupFlag(h.country)} ${groupTitle(h.country)}", color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(h.startMs)) +
                                " · " + dur(h.endMs - h.startMs), color = BDColors.Text2, fontSize = 11.sp)
                        }
                        Text("↓${fmtBytes(h.down)}  ↑${fmtBytes(h.up)}", color = BDColors.Text2, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

private fun dur(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    return if (t >= 3600) "%d ч %02d мин".format(t / 3600, t / 60 % 60) else "%02d:%02d".format(t / 60, t % 60)
}


@Composable
private fun Stat(label: String, value: String, m: Modifier) {
    Column(m.clip(RoundedCornerShape(14.dp)).background(Color(0x14FFFFFF)).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(value, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, color = BDColors.Text2, fontSize = 10.sp)
    }
}

@Composable
private fun PHeader(t: String) = Text(
    t, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
    modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 8.dp),
)

@Composable
private fun PGroup(content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp))) { content() }

@Composable
private fun PDiv() = Box(Modifier.padding(start = 64.dp).fillMaxWidth().height(1.dp).background(BDColors.Line))

@Composable
private fun PTile(icon: ImageVector) = Box(
    Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(BDColors.Chip).border(1.dp, BDColors.Line, RoundedCornerShape(12.dp)),
    contentAlignment = Alignment.Center,
) { Icon(icon, null, Modifier.size(19.dp), tint = Color.White) }

@Composable
private fun PRow(icon: ImageVector, title: String, sub: String?, onClick: (() -> Unit)?) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() } else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PTile(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            sub?.let { Text(it, color = BDColors.Text2, fontSize = 12.sp, maxLines = 2) }
        }
        if (onClick != null) Icon(BDIcons.Chevron, null, Modifier.size(20.dp), tint = BDColors.Text2)
    }
}

@Composable
private fun PToggle(icon: ImageVector, title: String, sub: String, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); set(!on) }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PTile(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = BDColors.Text2, fontSize = 12.sp, maxLines = 2)
        }
        Switch(
            on, { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); set(it) }, enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = BDColors.Red, checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = BDColors.Text2, uncheckedTrackColor = Color(0xFF2A2629), uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}
