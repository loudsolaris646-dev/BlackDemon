package online.blackdemon.app.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.BuildConfig
import online.blackdemon.app.UiState
import online.blackdemon.app.core.BD
import online.blackdemon.app.vpn.xrayVersion

@Composable
fun SettingsScreen(s: UiState, vm: AppViewModel, open: (Screen) -> Unit, back: (() -> Unit)?) {
    val uri = LocalUriHandler.current
    var confirm by remember { mutableStateOf(false) }
    val colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    val sw = SwitchDefaults.colors(checkedTrackColor = BDColors.Gold, checkedThumbColor = BDColors.OnGold)

    Column(Modifier.fillMaxSize()) {
        TopBar("Настройки", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Group {
                ListItem(
                    headlineContent = { Text("Подключаться при запуске") },
                    supportingContent = { Text("Быстрое соединение сразу после открытия") },
                    trailingContent = { Switch(s.autoConnect, { vm.setAutoConnect(it) }, colors = sw) }, colors = colors,
                )
                ListItem(
                    headlineContent = { Text("Уведомления о соединении") },
                    supportingContent = { Text("Смена транспорта, доступность стран, сбои подключения") },
                    trailingContent = { Switch(s.notifyStatus, { vm.setNotifyStatus(it) }, colors = sw) }, colors = colors,
                )
                ListItem(
                    headlineContent = { Text("Ускорение мобильной сети") },
                    supportingContent = { Text("Быстрее открываются страницы и видео, стабильнее при слабом сигнале") },
                    trailingContent = { Switch(s.mobileBoost, { vm.setMobileBoost(it) }, colors = sw) }, colors = colors,
                )
            }
            Spacer(Modifier.height(12.dp))
            Group { EngineRow() }
            Spacer(Modifier.height(12.dp))
            Group {
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.Key, null) },
                    headlineContent = { Text("Ключ подписки") },
                    supportingContent = {
                        val ago = if (s.subUpdatedAt == 0L) "—" else ((System.currentTimeMillis() - s.subUpdatedAt) / 60000).let {
                            if (it < 1) "только что" else if (it < 60) "$it мин назад" else "${it / 60} ч назад"
                        }
                        Text("${s.maskedKey} · обновлено $ago")
                    },
                    trailingContent = {
                        if (s.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else IconButton(onClick = { vm.refreshNow() }) { Icon(Icons.Rounded.Sync, "Обновить") }
                    }, colors = colors,
                )
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.AltRoute, null) },
                    headlineContent = { Text("Маршрутизация") },
                    supportingContent = { Text(s.routing.mode.title + if (s.routing.bypassApps.isNotEmpty()) " · приложений без VPN: ${s.routing.bypassApps.size}" else "") },
                    modifier = Modifier.clickable { open(Screen.ROUTING) }, colors = colors,
                )
                NavRow("Подписка и устройства", Icons.Outlined.WorkspacePremium) { open(Screen.ACCOUNT) }
                NavRow("Поддержка", Icons.Outlined.SupportAgent) { uri.openUri(BD.SUPPORT_URL) }
                NavRow("Сайт", Icons.Outlined.Language) { uri.openUri(BD.SITE) }
            }
            Spacer(Modifier.height(12.dp))
            Group {
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.Info, null) },
                    headlineContent = { Text("Версия ${BuildConfig.VERSION_NAME}") },
                    supportingContent = {
                        Text(
                            when {
                                s.updateProgress != null -> "Загрузка обновления ${(s.updateProgress * 100).toInt()}%…"
                                s.updateChecking -> "Проверяем обновления…"
                                s.update != null -> "Доступна версия ${s.update.versionName}"
                                s.latestVersion != null -> "Актуальная версия · проверка каждые 10 мин"
                                else -> "Xray ${remember { xrayVersion() }}"
                            },
                            color = if (s.update != null) BDColors.Orange else BDColors.Text2,
                        )
                    },
                    trailingContent = {
                        when {
                            s.updateChecking || s.updateProgress != null ->
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = BDColors.Red)
                            s.update != null -> TextButton(onClick = { vm.installUpdate() }) { Text("Обновить", color = BDColors.Red, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                            else -> TextButton(onClick = { vm.checkUpdatesNow() }) { Text("Проверить", color = BDColors.Red) }
                        }
                    }, colors = colors,
                )
                ListItem(
                    leadingContent = { Icon(Icons.AutoMirrored.Outlined.Logout, null, tint = BDColors.Danger) },
                    headlineContent = { Text("Выйти и удалить ключ", color = BDColors.Danger) },
                    modifier = Modifier.clickableRow { confirm = true }, colors = colors,
                )
            }
        }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Удалить ключ?") },
        text = { Text("VPN отключится. Ключ можно снова получить в боте.") },
        confirmButton = { TextButton(onClick = { confirm = false; back?.invoke(); vm.logout() }) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } },
    )
}

/** Выбор ядра: Авто (sing-box → Xray), sing-box, Xray. */
@Composable
private fun EngineRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var engine by remember { mutableStateOf(online.blackdemon.app.vpn.XrayVpnService.engine(ctx)) }
    val active by online.blackdemon.app.vpn.VpnStatusBus.engine.collectAsState()
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text("Ядро", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Text(
            (active?.let { "Сейчас работает: $it. " } ?: "") +
                if (engine == "auto") "Авто: sing-box, при сбое — Xray." else "Применится при следующем подключении.",
            color = BDColors.Text2, fontSize = 13.sp,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("auto" to "Авто", "singbox" to "sing-box", "xray" to "Xray").forEach { (id, title) ->
                val on = engine == id
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (on) BDColors.Red else Color(0x14FFFFFF))
                        .clickable { engine = id; online.blackdemon.app.vpn.XrayVpnService.setEngine(ctx, id) },
                    contentAlignment = Alignment.Center,
                ) { Text(title, color = Color.White, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp))) { content() }
}

@Composable
private fun NavRow(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(icon, null) },
        headlineContent = { Text(title) },
        modifier = Modifier.clickableRow(onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

private fun Modifier.clickableRow(onClick: () -> Unit) = this.clickable(onClick = onClick)
