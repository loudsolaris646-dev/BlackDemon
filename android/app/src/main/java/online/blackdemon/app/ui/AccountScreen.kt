package online.blackdemon.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.UiState

/** Подписка, трафик, устройства и тарифы — данные напрямую из панели. */
@Composable
fun AccountScreen(s: UiState, vm: AppViewModel, openPlans: () -> Unit, back: () -> Unit) {
    LaunchedEffect(Unit) { vm.refreshAccount() }
    Column(Modifier.fillMaxSize()) {
        TopBar("Кабинет", back)
        val a = s.account
        if (a == null) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(80.dp)); CircularProgressIndicator(color = BDColors.Red)
            }
        } else AccountContent(s, vm, a, openPlans)
    }
}

@Composable
private fun AccountContent(s: UiState, vm: AppViewModel, a: online.blackdemon.app.data.Account, openPlans: () -> Unit) {
    val uri = LocalUriHandler.current
    run {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            val (label, color) = when (a.status) {
                "ACTIVE" -> "Активна" to BDColors.Green
                "EXPIRED" -> "Истекла" to BDColors.Orange
                "LIMITED" -> "Ограничена" to BDColors.Yellow
                "DISABLED" -> "Отключена" to BDColors.Danger
                else -> a.status to BDColors.Text2
            }
            BDCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.size(10.dp).clip(CircleShape).background(color))
                        Spacer(Modifier.width(8.dp)); Text(label, color = color, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(a.daysLeft?.let { "$it дн." } ?: "—", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                    if (a.expireAt != null) Text("до ${fmtDate(a.expireAt)}", color = BDColors.Text2)
                    Spacer(Modifier.height(16.dp))
                    GradientButton(if (a.active) "Продлить подписку" else "Выбрать тариф", Modifier.fillMaxWidth()) { openPlans() }
                }
            }
            Spacer(Modifier.height(12.dp))
            BDCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text("Трафик", color = BDColors.Text2)
                    Text(
                        if (a.limitBytes == 0L) "${fmtBytes(a.usedBytes)} · безлимит" else "${fmtBytes(a.usedBytes)} из ${fmtBytes(a.limitBytes)}",
                        fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    )
                    if (a.limitBytes > 0) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { (a.usedBytes.toFloat() / a.limitBytes).coerceIn(0f, 1f) },
                            color = BDColors.Red, trackColor = BDColors.CardHi, modifier = Modifier.fillMaxWidth().height(8.dp),
                        )
                    }
                }
            }

            Section("Устройства", "${a.devices.size} из ${a.deviceLimit}")
            a.devices.forEach { d ->
                val me = d.hwid == s.myHwid
                val name = d.model.ifEmpty { d.platform.ifEmpty { "Устройство" } }
                BDCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.PhoneAndroid, null, tint = if (me) BDColors.Red else BDColors.Text2)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (me) "$name · это устройство" else name)
                            Text(
                                listOf(d.platform, d.osVersion, d.addedAt?.let { "с ${fmtDate(it)}" } ?: "").filter { it.isNotEmpty() }.joinToString(" · "),
                                color = BDColors.Text2, fontSize = 12.sp,
                            )
                        }
                        if (!me) IconButton(onClick = { vm.deleteDevice(d.hwid) }) { Icon(Icons.Outlined.LinkOff, "Отвязать", tint = BDColors.Text2) }
                    }
                }
            }
            if (a.devices.isEmpty()) Text("Пока нет подключённых устройств", color = BDColors.Text2, modifier = Modifier.padding(12.dp))

            Section("Аккаунт", s.maskedKey)
            BDCard(Modifier.fillMaxWidth()) {
                Column {
                    AccountLink("Открыть бота", "оплата, ключи, пробный период") { uri.openUri(online.blackdemon.app.core.BD.MINIAPP) }
                    AccountLink("Поддержка", "ответим в Telegram") { uri.openUri(online.blackdemon.app.core.BD.SUPPORT_URL) }
                    AccountLink("Вопросы об оплате", "раздел «Тарифы и оплата» в @blackdemon_hub") { uri.openUri(online.blackdemon.app.core.BD.topic("plans")) }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun AccountLink(title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, color = BDColors.Text2, fontSize = 12.sp)
        }
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = BDColors.Text2, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Section(title: String, sub: String) {
    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.Bottom) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(sub, color = BDColors.Text2, fontSize = 12.sp)
    }
}
