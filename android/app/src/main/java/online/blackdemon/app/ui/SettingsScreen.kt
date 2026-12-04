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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.BuildConfig
import online.blackdemon.app.UiState
import online.blackdemon.app.core.BD

/**
 * Профиль — как в боте: баланс, тариф, дни, трафик, личный кабинет, ссылка, версия.
 * Ниже — основные настройки приложения. Ядро и сервер приложение выбирает само.
 */
@Composable
fun SettingsScreen(s: UiState, vm: AppViewModel, open: (Screen) -> Unit, back: (() -> Unit)?) {
    val uri = LocalUriHandler.current
    val clip = LocalClipboardManager.current
    var confirm by remember { mutableStateOf(false) }
    var showPass by remember { mutableStateOf(false) }
    var showLink by remember { mutableStateOf(false) }
    val a = s.account
    val days = a?.daysLeft ?: s.subInfo.expireMs?.let { ((it - System.currentTimeMillis()) / 86_400_000).toInt() }
    val active = (a?.active ?: true) && (days == null || days >= 0)
    val copy: (String) -> Unit = { clip.setText(AnnotatedString(it)); vm.showToast("Скопировано") }

    Column(Modifier.fillMaxSize()) {
        TopBar("Профиль", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {

            // ── шапка: статус и срок
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(BDColors.Red.copy(alpha = 0.22f), Color(0x0FFFD27A))))
                    .border(1.dp, BDColors.Red.copy(alpha = 0.45f), RoundedCornerShape(22.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(online.blackdemon.app.R.drawable.ic_logo), null, Modifier.size(56.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(a?.tariff ?: if (active) "Ранг активен" else "Ранг истёк", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when { !active -> "Продли в боте, чтобы снова стать невидимым"; days != null -> "осталось ${days} дн." + (a?.expireAt?.let { " · до ${fmtDate(it)}" } ?: ""); else -> "без ограничения по сроку" },
                        color = BDColors.EmberSoft, fontSize = 13.sp,
                    )
                }
            }

            // ── подписка
            Section("Подписка") {
                InfoRow(Icons.Outlined.AccountBalanceWallet, "Баланс", a?.balance ?: "—")
                InfoRow(Icons.Outlined.WorkspacePremium, "Тариф", a?.tariff ?: if (active) "Активен" else "Нет активного")
                InfoRow(Icons.Outlined.EventAvailable, "Дней осталось", days?.toString() ?: "∞")
                TrafficRow(a?.usedBytes ?: 0, a?.limitBytes ?: 0)
                var topup by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Продлить", Modifier.weight(1f), filled = true) { open(Screen.PLANS) }
                    Pill("Пополнить баланс", Modifier.weight(1f)) {
                        if (a?.topups.isNullOrEmpty()) uri.openUri(a?.miniAppUrl ?: BD.miniApp("me")) else topup = !topup
                    }
                }
                // суммы пополнения картой (ЮMoney), как в Mini App
                androidx.compose.animation.AnimatedVisibility(topup && a != null) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        a?.topups?.forEach { t -> Pill("+${t.sum} ₽", Modifier.weight(1f)) { uri.openUri(t.url) } }
                    }
                }
            }

            // ── личный кабинет
            Section("Личный кабинет") {
                val login = a?.cabinetLogin
                val pass = a?.cabinetPassword
                InfoRow(Icons.Outlined.Person, "Логин", login ?: "—", onCopy = login?.let { { copy(it) } })
                InfoRow(
                    Icons.Outlined.Lock, "Пароль",
                    when { pass == null -> "—"; showPass -> pass; else -> "••••••••" },
                    onCopy = pass?.let { { copy(it) } },
                    extra = {
                        if (pass != null) Icon(if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showPass) "Скрыть" else "Показать",
                            Modifier.size(20.dp).clickable { showPass = !showPass }, tint = BDColors.Text2)
                    },
                )
                if (login == null && pass == null) Text(
                    "Логин и пароль выдаёт бот — открой его, чтобы получить доступ к кабинету.",
                    color = BDColors.Text2, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Row(Modifier.fillMaxWidth().padding(12.dp)) {
                    Pill("Открыть кабинет", Modifier.weight(1f)) { uri.openUri(a?.cabinetUrl ?: BD.SITE) }
                }
            }

            // ── ссылка подписки
            Section("Ссылка подписки") {
                InfoRow(
                    Icons.Outlined.Link, if (showLink) s.subUrl else "${BD.SUB_HOST}/${s.maskedKey}", "",
                    onCopy = s.subUrl.takeIf { it.isNotEmpty() }?.let { { copy(it) } },
                    extra = {
                        Icon(if (showLink) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showLink) "Скрыть" else "Показать",
                            Modifier.size(20.dp).clickable { showLink = !showLink }, tint = BDColors.Text2)
                    },
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val ago = if (s.subUpdatedAt == 0L) "—" else ((System.currentTimeMillis() - s.subUpdatedAt) / 60000).let {
                        if (it < 1) "только что" else if (it < 60) "$it мин назад" else "${it / 60} ч назад"
                    }
                    Text("Обновлена $ago · перед каждым подключением", color = BDColors.Text2, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    if (s.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BDColors.Red)
                    else Icon(Icons.Rounded.Sync, "Обновить", Modifier.size(22.dp).clickable { vm.refreshNow() }, tint = BDColors.Red)
                }
            }

            // ── версия
            Section("Приложение") {
                InfoRow(Icons.Outlined.SystemUpdate, "Установлена", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                InfoRow(
                    Icons.Outlined.SystemUpdate, "Актуальная",
                    when {
                        s.updateProgress != null -> "загрузка ${(s.updateProgress * 100).toInt()}%"
                        s.updateChecking -> "проверяем…"
                        s.update != null -> s.update.versionName
                        else -> (s.latestVersion ?: BuildConfig.VERSION_NAME) + " ✓"
                    },
                    valueColor = if (s.update != null) BDColors.Orange else BDColors.Green,
                )
                Row(Modifier.fillMaxWidth().padding(12.dp)) {
                    if (s.update != null) Pill("Обновить до ${s.update.versionName}", Modifier.weight(1f), filled = true) { vm.installUpdate() }
                    else Pill("Проверить обновления", Modifier.weight(1f)) { vm.checkUpdatesNow() }
                }
            }

            // ── основное
            Section("Основное") {
                ToggleRow("Подключаться при запуске", "Сразу после открытия приложения", s.autoConnect) { vm.setAutoConnect(it) }
                ToggleRow("Уведомления о соединении", "Сбои и восстановление подключения", s.notifyStatus) { vm.setNotifyStatus(it) }
                ToggleRow("Ускорение мобильной сети", "Быстрее страницы и видео при слабом сигнале", s.mobileBoost) { vm.setMobileBoost(it) }
                NavRow(Icons.Outlined.AltRoute, "Маршрутизация", s.routing.mode.title) { open(Screen.ROUTING) }
                NavRow(Icons.Outlined.Devices, "Устройства", a?.let { "${it.devices.size} из ${it.deviceLimit}" }) { open(Screen.ACCOUNT) }
                NavRow(Icons.Outlined.DataUsage, "Приложения без VPN",
                    if (s.routing.bypassApps.isEmpty()) "все через VPN" else "${s.routing.bypassApps.size}") { open(Screen.APPS) }
                NavRow(Icons.Outlined.SupportAgent, "Поддержка", null) { uri.openUri(a?.supportUrl?.takeIf { it.isNotBlank() } ?: BD.SUPPORT_URL) }
                NavRow(Icons.Outlined.Language, "Бот и сайт", "@" + BD.BOT_URL.substringAfterLast('/')) { uri.openUri(a?.miniAppUrl ?: BD.miniApp("me")) }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(BDColors.Danger.copy(alpha = 0.10f))
                    .clickable { confirm = true }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.AutoMirrored.Outlined.Logout, null, tint = BDColors.Danger)
                Spacer(Modifier.width(12.dp))
                Text("Выйти и удалить ключ", color = BDColors.Danger, fontWeight = FontWeight.SemiBold)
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

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(title.uppercase(), color = BDColors.Text2, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 8.dp))
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp))) { content() }
}

@Composable
private fun InfoRow(
    icon: ImageVector, label: String, value: String,
    valueColor: Color = Color.White,
    onCopy: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = BDColors.Neon)
        Spacer(Modifier.width(12.dp))
        Text(label, color = if (value.isEmpty()) Color.White else BDColors.Text2, fontSize = 14.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (value.isNotEmpty()) Text(value, color = valueColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
        extra?.let { Spacer(Modifier.width(12.dp)); it() }
        onCopy?.let {
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Outlined.ContentCopy, "Скопировать $label", Modifier.size(19.dp).clickable(onClick = it), tint = BDColors.Text2)
        }
    }
}

@Composable
private fun TrafficRow(used: Long, limit: Long) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.DataUsage, null, Modifier.size(20.dp), tint = BDColors.Neon)
            Spacer(Modifier.width(12.dp))
            Text("Трафик", color = BDColors.Text2, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(fmtBytes(used) + " / " + (if (limit > 0) fmtBytes(limit) else "∞"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        if (limit > 0) {
            val f = (used.toFloat() / limit).coerceIn(0f, 1f)
            Box(Modifier.padding(top = 8.dp, start = 32.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x1AFFFFFF))) {
                Box(Modifier.fillMaxWidth(f.coerceAtLeast(0.02f)).height(5.dp).clip(RoundedCornerShape(3.dp))
                    .background(if (f > 0.9f) BDColors.Danger else BDColors.Red))
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { set(!on) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp)
            Text(sub, color = BDColors.Text2, fontSize = 12.sp)
        }
        Switch(on, set, colors = SwitchDefaults.colors(checkedTrackColor = BDColors.Red, checkedThumbColor = Color.White,
            checkedBorderColor = Color.Transparent, uncheckedTrackColor = Color(0xFF2A2629), uncheckedThumbColor = BDColors.Text2,
            uncheckedBorderColor = Color.Transparent))
    }
}

@Composable
private fun NavRow(icon: ImageVector, title: String, value: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = BDColors.Neon)
        Spacer(Modifier.width(12.dp))
        Text(title, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
        value?.let { Text(it, color = BDColors.Text2, fontSize = 13.sp, maxLines = 1) }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = BDColors.Text2)
    }
}

@Composable
private fun Pill(text: String, m: Modifier = Modifier, filled: Boolean = false, onClick: () -> Unit) {
    Box(
        m.height(44.dp).clip(RoundedCornerShape(14.dp))
            .then(if (filled) Modifier.liquidPill(RoundedCornerShape(14.dp)) else Modifier.background(BDColors.Chip).border(1.dp, BDColors.Line, RoundedCornerShape(14.dp)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (filled) BDColors.OnGold else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}
