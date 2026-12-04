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
            s.account?.let { a -> BalanceCard(a, uri::openUri) }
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
                        .clickable { payFor = p }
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
            GradientButton("Открыть BlackDemon в Telegram", Modifier.fillMaxWidth()) { uri.openUri(BD.miniApp("ranks")) }
            Spacer(Modifier.height(24.dp))
        }
    }
    payFor?.let { p ->
        val a = s.account
        val stars = a?.starsUrl ?: BD.miniApp("ranks")
        androidx.compose.ui.window.Dialog(onDismissRequest = { payFor = null }) {
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp), strong = true).padding(20.dp)) {
                Text("Ранг «${p.title}»", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("${p.days} дней тени. Срок добавится к текущему.", color = BDColors.Text2, fontSize = 13.sp)
                Spacer(Modifier.height(16.dp))
                if (a != null && p.rub > 0) {
                    val enough = a.balanceRub >= p.rub
                    PayOption(
                        "С баланса · ${p.rub} ₽",
                        if (enough) "Сейчас на балансе ${a.balance ?: "${a.balanceRub} ₽"}" else "Не хватает ${p.rub - a.balanceRub} ₽ — пополните ниже",
                        enabled = enough, loading = s.buying == p.code, accent = true,
                    ) { vm.buyFromBalance(p.code); payFor = null }
                }
                yoomoneyLink(p, subId)?.let { link ->
                    PayOption("Картой · ЮMoney${if (p.rub > 0) " · ${p.rub} ₽" else ""}", "Visa, Mastercard, МИР") { payFor = null; uri.openUri(link) }
                }
                PayOption("Звёзды Telegram · ${p.stars} ⭐", "Откроется Mini App в Telegram") { payFor = null; uri.openUri(stars) }
            }
        }
    }
}

@Composable
private fun PayOption(title: String, sub: String, enabled: Boolean = true, loading: Boolean = false, accent: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp)
            .background(if (accent && enabled) Brush.linearGradient(listOf(BDColors.GoldDeep, BDColors.Red)) else Brush.linearGradient(listOf(Color(0x14FFFFFF), Color(0x0AFFFFFF))), shape)
            .border(1.dp, Color(0x22FFFFFF), shape)
            .clickable(enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (enabled) Color.White else BDColors.Text2)
            Text(sub, fontSize = 12.sp, color = if (accent && enabled) Color(0xDDFFFFFF) else BDColors.Text2)
        }
        if (loading) CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), color = Color.White, strokeWidth = 2.dp)
    }
}

/** Баланс и пополнение картой — как в Mini App. */
@Composable
fun BalanceCard(a: online.blackdemon.app.data.Account, open: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Баланс", color = BDColors.Text2, fontSize = 12.sp)
                Text(a.balance ?: "${a.balanceRub} ₽", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            a.tariff?.let { Text(it, color = BDColors.Neon, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
        if (a.topups.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("Пополнить картой", color = BDColors.Text2, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                a.topups.forEach { t ->
                    Text(
                        "+${t.sum} ₽", fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(horizontal = 3.dp)
                            .border(1.dp, BDColors.Red.copy(alpha = .55f), RoundedCornerShape(12.dp))
                            .clickable { open(t.url) }.padding(vertical = 8.dp),
                    )
                }
            }
        }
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
