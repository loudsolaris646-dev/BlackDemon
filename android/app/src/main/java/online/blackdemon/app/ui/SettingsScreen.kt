package online.blackdemon.app.ui

import androidx.compose.material.icons.outlined.Shield
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.rotate
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Tune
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
    var showLogin by remember { mutableStateOf(false) }
    var showPass by remember { mutableStateOf(false) }
    var topup by remember { mutableStateOf(false) }
    val a = s.account
    val days = a?.daysLeft ?: s.subInfo.expireMs?.let { ((it - System.currentTimeMillis()) / 86_400_000).toInt() }
    val active = (a?.active ?: true) && (days == null || days >= 0)
    val copy: (String) -> Unit = { clip.setText(AnnotatedString(it)); vm.showToast("Скопировано") }

    Column(Modifier.fillMaxSize()) {
        TopBar("Профиль", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {

            // ── статус подписки: тариф, срок, полоса
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF2A0710), Color(0xFF120609), BDColors.Card)))
                    .border(1.dp, Brush.verticalGradient(listOf(Color(0x66FF2B4A), Color(0x22FF2B4A), Color(0x99FF2B4A))), RoundedCornerShape(24.dp)).padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ТАРИФ", color = BDColors.Text2, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold)
                        Text(a?.tariff ?: if (active) "Подписка активна" else "Подписка истекла", color = Color.White, fontSize = 18.sp,
                            fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val c = if (active) Color(0xFF3DDC84) else BDColors.Danger
                    Row(Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
                        Spacer(Modifier.width(5.dp))
                        Text(if (active) "Активна" else "Истекла", color = c, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
                    Text(days?.coerceAtLeast(0)?.toString() ?: "∞", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black)
                    Text(" дн.", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 7.dp))
                    Spacer(Modifier.weight(1f))
                    Text(a?.expireAt?.let { "до ${fmtDate(it)}" } ?: "", color = BDColors.Text2, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                }
                val frac = if (days == null) 1f else (days / 30f).coerceIn(0.03f, 1f)
                Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x22FFFFFF))) {
                    Box(Modifier.fillMaxWidth(frac).height(5.dp).clip(RoundedCornerShape(3.dp))
                        .background(Brush.horizontalGradient(listOf(BDColors.GoldDeep, BDColors.Red, BDColors.Neon))))
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(46.dp).liquidPill(RoundedCornerShape(23.dp)).clickable { open(Screen.PLANS) },
                    contentAlignment = Alignment.Center) { Text("Продлить подписку", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            }

            // ── настройки приложения
            CabHeader("Настройки приложения")
            AppSettings(s, vm, open, onLogout = { back?.invoke() }, showLogout = false)

            // ── баланс
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Outlined.AccountBalanceWallet)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Баланс", color = BDColors.Text2, fontSize = 12.sp)
                        Text(a?.balance ?: a?.let { "${it.balanceRub} ₽" } ?: "—", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().height(46.dp).liquidPill(RoundedCornerShape(23.dp))
                        .clickable { if (a?.topups.isNullOrEmpty()) uri.openUri(a?.miniAppUrl ?: BD.miniApp("me")) else topup = !topup },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp), tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text("Пополнить", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                androidx.compose.animation.AnimatedVisibility(topup && a != null) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        a?.topups?.forEach { t -> Pill("+${t.sum} ₽", Modifier.weight(1f)) { uri.openUri(t.url) } }
                    }
                }
            }

            // ── аккаунт
            CabHeader("Аккаунт")
            CabGroup {
                CabRow(Icons.Outlined.Person, "Личный кабинет", null, onClick = { uri.openUri(a?.cabinetUrl ?: BD.SITE) })
                CabDivider()
                CabRow(Icons.Outlined.Badge, "Ваш ключ", s.maskedKey.ifEmpty { "—" },
                    trailing = { Icon(Icons.Outlined.ContentCopy, "Копировать", Modifier.size(16.dp), tint = BDColors.Text2) },
                    onClick = { s.subUrl.takeIf { it.isNotEmpty() }?.let(copy) })
                CabDivider()
                CabRow(BDIcons.Crown, "Основной тариф", a?.tariff ?: "—", onClick = { open(Screen.PLANS) })
                CabDivider()
                CabRow(Icons.Outlined.ManageAccounts, "Данные для входа", null, expanded = showLogin, onClick = { showLogin = !showLogin })
                androidx.compose.animation.AnimatedVisibility(showLogin) {
                    Column(Modifier.padding(start = 66.dp, end = 14.dp, bottom = 10.dp)) {
                        val login = a?.cabinetLogin; val pass = a?.cabinetPassword
                        Cred("Логин", login ?: "—") { login?.let(copy) }
                        Spacer(Modifier.height(6.dp))
                        Cred("Пароль", if (pass == null) "—" else if (showPass) pass else "••••••••", reveal = pass != null,
                            shown = showPass, onReveal = { showPass = !showPass }) { pass?.let(copy) }
                    }
                }
            }

            // ── устройства и трафик
            CabHeader("Устройства и трафик")
            CabGroup {
                CabRow(Icons.Outlined.Devices, "Управление устройствами", a?.let { "${it.devices.size} из ${it.deviceLimit}" } ?: "—",
                    onClick = { open(Screen.ACCOUNT) })
                CabDivider()
                CabRow(Icons.Outlined.DataUsage, "Трафик",
                    a?.let { if (it.limitBytes > 0) fmtBytes(it.usedBytes) + " из " + fmtBytes(it.limitBytes) else fmtBytes(it.usedBytes) + " · безлимит" } ?: "—")
                CabDivider()
                CabRow(Icons.Outlined.Link, "Ссылка подписки", "копировать",
                    trailing = {
                        if (s.busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = BDColors.Red)
                        else Icon(Icons.Rounded.Sync, "Обновить", Modifier.size(18.dp).clip(CircleShape).clickable { vm.refreshNow() }, tint = BDColors.Text2)
                    },
                    onClick = { s.subUrl.takeIf { it.isNotEmpty() }?.let(copy) })
            }

            // ── помощь
            CabHeader("Помощь")
            CabGroup {
                CabRow(Icons.Outlined.SupportAgent, "Поддержка онлайн", null, onClick = { open(Screen.SUPPORT) })
                CabDivider()
                CabRow(Icons.Outlined.Speed, "Диагностика подключения", null, onClick = { open(Screen.DIAG) })
            }
            LogoutButton(vm) { back?.invoke() }

        }
    }
}

@Composable
private fun CabHeader(t: String) = Text(
    t, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
    modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 8.dp),
)

@Composable
private fun CabGroup(content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp))) { content() }

@Composable
private fun CabDivider() = Box(Modifier.padding(start = 66.dp).fillMaxWidth().height(1.dp).background(BDColors.Line))

@Composable
private fun IconTile(icon: ImageVector) =
    Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(24.dp), tint = Color.White) }

/** Строка кабинета: иконка в плитке, название, значение справа, стрелка. */
@Composable
private fun CabRow(
    icon: ImageVector, title: String, value: String?, expanded: Boolean? = null,
    trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Spacer(Modifier.width(14.dp))
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        value?.let { Text(it, color = BDColors.Text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp).widthIn(max = 160.dp)) }
        trailing?.let { Spacer(Modifier.width(8.dp)); it() }
        if (onClick != null) {
            Spacer(Modifier.width(6.dp))
            Icon(BDIcons.Chevron, null,
                Modifier.size(20.dp).rotate(if (expanded == true) 90f else 0f), tint = BDColors.Text2)
        }
    }
}

@Composable
private fun Cred(label: String, value: String, reveal: Boolean = false, shown: Boolean = false, onReveal: () -> Unit = {}, onCopy: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(BDColors.Chip).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = BDColors.Text2, fontSize = 11.sp)
            Text(value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (reveal) Icon(if (shown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (shown) "Скрыть" else "Показать",
            Modifier.size(18.dp).clip(CircleShape).clickable(onClick = onReveal), tint = BDColors.Text2)
        Spacer(Modifier.width(12.dp))
        Icon(Icons.Outlined.ContentCopy, "Копировать", Modifier.size(16.dp).clip(CircleShape).clickable(onClick = onCopy), tint = BDColors.Text2)
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(title.uppercase(), color = BDColors.Text2, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 6.dp))
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp))) { content() }
}

@Composable
private fun InfoRow(
    icon: ImageVector, label: String, value: String,
    valueColor: Color = Color.White,
    onCopy: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = BDColors.Neon)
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
    Row(Modifier.fillMaxWidth().clickable { set(!on) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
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
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable(onClick = onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = BDColors.Neon)
        Spacer(Modifier.width(12.dp))
        Text(title, color = Color.White, fontSize = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
        // подпись справа не сжимает заголовок: ограничена по ширине и обрезается многоточием
        value?.let { Text(it, color = BDColors.Text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp).widthIn(max = 150.dp)) }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = BDColors.Text2)
    }
}

@Composable
private fun Pill(text: String, m: Modifier = Modifier, filled: Boolean = false, onClick: () -> Unit) {
    Box(
        m.height(40.dp).clip(RoundedCornerShape(14.dp))
            .then(if (filled) Modifier.liquidPill(RoundedCornerShape(14.dp)) else Modifier.background(Color(0xFF120A0C)).border(1.dp, Color(0x40FF2B4A), RoundedCornerShape(14.dp)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}


@Composable
private fun StatTile(m: Modifier, icon: ImageVector, value: String, label: String, onClick: (() -> Unit)? = null) {
    Column(
        m.glass(RoundedCornerShape(18.dp)).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = BDColors.Red)
        Text(value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp))
        Text(label, color = BDColors.Text2, fontSize = 11.sp, maxLines = 1)
    }
}


/** Настройки приложения — прямо в «Профиле» (отдельной шестерёнки больше нет). */
@Composable
fun AppSettings(s: UiState, vm: AppViewModel, open: (Screen) -> Unit, onLogout: () -> Unit = {}, showLogout: Boolean = true) {
    val uri = LocalUriHandler.current
    val a = s.account
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
            // ── настройки
            Section("Уведомления и сеть") {
                ToggleRow("Всплывающие уведомления", "Новости и обновления сразу, поверх экрана", s.popups) { vm.setPopups(it) }
                ToggleRow("Уведомления о соединении", "Сбои и восстановление", s.notifyStatus) { vm.setNotifyStatus(it) }
                ToggleRow("Оптимизация под сеть", "Сейчас: ${s.netProfile.label} · авто-настройка Wi-Fi / 5G / LTE / 3G", s.mobileBoost) { vm.setMobileBoost(it) }
                NavRow(BDIcons.Shield, "Защита и маршрутизация", null) { open(Screen.PROTECT) }
            }

            // ── помощь и версия
            // поддержка и диагностика — в разделе «Помощь» профиля, здесь не дублируем
            Section("О приложении") {
                NavRow(Icons.Outlined.Language, "Telegram-бот", "@" + BD.BOT_URL.substringAfterLast('/')) { uri.openUri(a?.miniAppUrl ?: BD.miniApp("me")) }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.SystemUpdate, null, Modifier.size(20.dp), tint = BDColors.Neon)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Версия ${BuildConfig.VERSION_NAME}", color = Color.White, fontSize = 14.sp)
                        Text(
                            when {
                                s.updateProgress != null -> "загрузка ${(s.updateProgress * 100).toInt()}%"
                                s.updateChecking -> "проверяем…"
                                s.update != null -> "доступна ${s.update.versionName}"
                                else -> "последняя версия"
                            },
                            color = if (s.update != null) BDColors.Orange else BDColors.Text2, fontSize = 12.sp,
                        )
                    }
                    Text(
                        if (s.update != null) "Обновить" else "Проверить", color = BDColors.Neon, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(BDColors.Chip)
                            .clickable { if (s.update != null) vm.installUpdate() else vm.checkUpdatesNow() }.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            if (showLogout) Text(
                "Выйти и удалить ключ", color = BDColors.Danger.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(14.dp)).clickable { confirm = true }.padding(12.dp),
            )
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Удалить ключ?") },
        text = { Text("VPN отключится. Ключ можно снова получить в боте.") },
        confirmButton = { TextButton(onClick = { confirm = false; onLogout(); vm.logout() }) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } },
    )
}


/** Старый адрес «Настройки» — те же пункты отдельным экраном. */
@Composable
fun PrefsScreen(s: UiState, vm: AppViewModel, open: (Screen) -> Unit, back: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Настройки", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 20.dp)) {
            AppSettings(s, vm, open, onLogout = back)
        }
    }
}


/** «Выйти и удалить ключ» с подтверждением — внизу профиля. */
@Composable
private fun LogoutButton(vm: AppViewModel, onLogout: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Text(
        "Выйти и удалить ключ", color = BDColors.Danger.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(14.dp)).clickable { confirm = true }.padding(12.dp),
    )
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Удалить ключ?") },
        text = { Text("VPN отключится. Ключ можно снова получить в боте.") },
        confirmButton = { TextButton(onClick = { confirm = false; onLogout(); vm.logout() }) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } },
    )
}
