package online.blackdemon.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.UiState
import online.blackdemon.app.core.BD

/** Тарифы — те же, что в боте; оплата Telegram Stars в боте, подписка продлевается сразу. */
@Composable
fun PlansScreen(s: UiState, vm: AppViewModel, back: () -> Unit) {
    val uri = LocalUriHandler.current
    LaunchedEffect(Unit) { vm.loadPlansNow() }
    var payFor by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<online.blackdemon.app.data.Plan?>(null) }
    val subId = s.subUrl.substringAfterLast('/')
    Column(Modifier.fillMaxSize()) {
        TopBar("Ранги", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            s.account?.let { a ->
                Text(
                    when {
                        !a.active -> "Подписка неактивна — выберите тариф, доступ откроется сразу после оплаты"
                        a.daysLeft != null -> "Осталось ${a.daysLeft} дн. Новый срок добавится к текущему."
                        else -> "Новый срок добавится к текущему."
                    },
                    color = BDColors.Text2, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                Perk(Icons.Outlined.Speed, "Без лимита\nскорости", Modifier.weight(1f))
                Perk(Icons.Outlined.Public, "Все\nстраны", Modifier.weight(1f))
                Perk(Icons.Outlined.Devices, "До ${s.account?.deviceLimit ?: 3}\nустройств", Modifier.weight(1f))
            }
            val plans = s.plans
            if (plans.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = BDColors.Red) }
            }
            val bestCode = plans.maxByOrNull { it.discount }?.takeIf { it.discount > 0 }?.code
            plans.forEach { p ->
                val best = p.code == bestCode
                val shape = RoundedCornerShape(22.dp)
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp).glass(shape, strong = best)
                        .then(if (best) Modifier.border(1.5.dp, Brush.linearGradient(listOf(BDColors.Red, BDColors.Orange)), shape) else Modifier)
                        .clickable {
                            // есть оплата картой — даём выбор; иначе сразу бот (звёзды Telegram)
                            if (yoomoneyLink(p, subId) != null) payFor = p else uri.openUri(BD.BOT_URL + "?start=buy_${p.code}")
                        }
                        .padding(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                if (p.discount > 0) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "−${p.discount}%", color = BDColors.OnGold, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                        modifier = Modifier.background(BDColors.Glow, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                if (p.perMonth > 0 && p.days > 31) "${p.perMonth} ⭐ в месяц · ${p.days} дней" else "${p.days} дней",
                                color = BDColors.Text2, fontSize = 13.sp,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${p.stars} ⭐", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                            if (p.rub > 0) Text("или ${p.rub} ₽", color = BDColors.Text2, fontSize = 12.sp)
                            if (best) Text("выгоднее всего", color = BDColors.Orange, fontSize = 11.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Bolt, null, tint = BDColors.Orange)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Оплата звёздами Telegram в нашем боте или картой через ЮMoney. После оплаты подписка продлится " +
                        "автоматически — приложение обновится само.",
                    color = BDColors.Text2, fontSize = 12.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            GradientButton("Открыть бота", Modifier.fillMaxWidth()) { uri.openUri(BD.BOT_URL) }
            Spacer(Modifier.height(24.dp))
        }
    }
    payFor?.let { p ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { payFor = null },
            containerColor = BDColors.Sheet,
            title = { Text("Оплата · ${p.title}") },
            text = { Text("Как удобнее оплатить?", color = BDColors.Text2) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { payFor = null; yoomoneyLink(p, subId)?.let { uri.openUri(it) } }) {
                    Text("Картой · ЮMoney" + if (p.rub > 0) " · ${p.rub} ₽" else "", color = BDColors.Red, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { payFor = null; uri.openUri(BD.BOT_URL + "?start=buy_${p.code}") }) {
                    Text("Звёзды Telegram · ${p.stars} ⭐", color = Color.White)
                }
            },
        )
    }
}

@Composable
private fun Perk(icon: ImageVector, text: String, m: Modifier) {
    Column(m.padding(horizontal = 4.dp).glass(RoundedCornerShape(18.dp)).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = BDColors.Red)
        Spacer(Modifier.height(6.dp))
        Text(text, fontSize = 12.sp, color = Color.White, lineHeight = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/**
 * Ссылка оплаты картой через ЮMoney. Сервер может прислать готовую (yoomoney_url),
 * иначе собираем форму quickpay на кошелёк из BD.YOOMONEY_WALLET.
 * label = ключ подписки и тариф: по нему сервер (HTTP-уведомления ЮMoney) продлевает именно эту подписку.
 */
fun yoomoneyLink(p: online.blackdemon.app.data.Plan, subId: String): String? {
    if (p.yoomoneyUrl.isNotBlank()) return p.yoomoneyUrl
    if (BD.YOOMONEY_WALLET.isBlank() || p.rub <= 0 || subId.isBlank()) return null
    fun e(x: String) = java.net.URLEncoder.encode(x, "UTF-8")
    return "https://yoomoney.ru/quickpay/confirm?receiver=${BD.YOOMONEY_WALLET}&quickpay-form=button" +
        "&targets=${e("BlackDemon · ${p.title}")}&sum=${p.rub}&paymentType=AC" +
        "&label=${e("$subId:${p.code}")}&successURL=${e(BD.BOT_URL)}"
}
