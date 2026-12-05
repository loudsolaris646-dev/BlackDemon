package online.blackdemon.app.ui

import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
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
    val plans = s.plans
    val bestCode = plans.maxByOrNull { it.discount }?.takeIf { it.discount > 0 }?.code
    var pick by androidx.compose.runtime.remember(plans) { androidx.compose.runtime.mutableStateOf(bestCode ?: plans.firstOrNull()?.code) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Тарифы", back)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            // ── текущее состояние + баланс
            s.account?.let { a -> BalanceCard(a, uri::openUri) }

            // ── что входит
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Perk(Icons.Outlined.Speed, "Без лимита", Modifier.weight(1f))
                Perk(Icons.Outlined.Public, "Все страны", Modifier.weight(1f))
                Perk(Icons.Outlined.Devices, "${s.account?.deviceLimit ?: 3} устройства", Modifier.weight(1f))
            }

            if (plans.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = BDColors.Red) }
            }
            // ── тарифы: выбор как радиокнопки
            plans.forEach { p ->
                val sel = p.code == pick
                val shape = RoundedCornerShape(20.dp)
                Box(Modifier.padding(top = if (p.code == bestCode) 8.dp else 0.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(shape)
                        .background(Brush.verticalGradient(listOf(Color(0xFF140A0D), if (sel) Color(0xFF2A0A12) else Color(0xFF0C0809))))
                        .border(if (sel) 1.5.dp else 1.dp, if (sel) BDColors.Red else Color(0x26FF2B4A), shape)
                        .clickable { pick = p.code }.padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        Text(
                            "${p.days} дней" + (if (p.rub > 0 && p.days > 31) " · ${p.rub * 30 / p.days} ₽/мес" else "") +
                                (if (p.discount > 0) " · −${p.discount}%" else ""),
                            color = BDColors.Text2, fontSize = 12.sp,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (p.rub > 0) "${p.rub} ₽" else "${p.stars} ⭐", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        if (p.rub > 0) Text("${p.stars} ⭐", color = BDColors.Text2, fontSize = 11.sp)
                    }
                    Box(Modifier.padding(horizontal = 10.dp).width(1.dp).height(28.dp).background(Color(0x22FFFFFF)))
                    // выбор — как у серверов
                    Box(Modifier.size(22.dp).clip(CircleShape).background(if (sel) BDColors.Red else Color.Transparent)
                        .border(1.5.dp, if (sel) BDColors.Red else BDColors.Text2, CircleShape), contentAlignment = Alignment.Center) {
                        if (sel) Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (p.code == bestCode) Text(
                    "Выгодно", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = (-44).dp, y = (-8).dp)
                        .clip(RoundedCornerShape(10.dp)).background(Color(0xFF3A0A14)).border(1.dp, BDColors.Red, RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
                }
            }
            Text(
                "Срок добавляется к текущему. Оплата с баланса, картой (ЮMoney) или звёздами Telegram — подписка продлится сама.",
                color = BDColors.Text2, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
        // ── закреплённая кнопка оплаты
        plans.firstOrNull { it.code == pick }?.let { p ->
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).height(52.dp)
                    .liquidPill(RoundedCornerShape(26.dp)).clickable { payFor = p },
                contentAlignment = Alignment.Center,
            ) {
                Text("Оплатить «${p.title}» · " + (if (p.rub > 0) "${p.rub} ₽" else "${p.stars} ⭐"),
                    color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    payFor?.let { p ->
        val a = s.account
        val stars = a?.starsUrl ?: BD.miniApp("ranks")
        androidx.compose.ui.window.Dialog(onDismissRequest = { payFor = null }) {
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp), strong = true).padding(20.dp)) {
                Text("Тариф «${p.title}»", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("${p.days} дней. Срок добавится к текущему.", color = BDColors.Text2, fontSize = 13.sp)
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
            .background(if (accent && enabled) Brush.verticalGradient(listOf(Color(0xFF4A0C18), Color(0xFF14070A)))
                else Brush.verticalGradient(listOf(Color(0xFF140A0D), Color(0xFF0C0809))), shape)
            .border(if (accent && enabled) 1.5.dp else 1.dp, if (accent && enabled) BDColors.Red else Color(0x33FF2B4A), shape)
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
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass(RoundedCornerShape(20.dp)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Баланс", color = BDColors.Text2, fontSize = 12.sp)
                Text(a.balance ?: "${a.balanceRub} ₽", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            }
            Column(horizontalAlignment = Alignment.End) {
                a.tariff?.let { Text(it, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                Text(if (!a.active) "неактивна" else a.daysLeft?.let { "ещё $it дн." } ?: "∞", color = if (a.active) BDColors.Neon else BDColors.Danger, fontSize = 12.sp)
            }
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
                            .background(Color(0xFF120A0C)).border(1.dp, Color(0x55FF2B4A), RoundedCornerShape(12.dp))
                            .clickable { open(t.url) }.padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Perk(icon: ImageVector, text: String, m: Modifier) {
    Row(m.glass(RoundedCornerShape(14.dp)).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(14.dp), tint = BDColors.Red)
        Spacer(Modifier.width(5.dp))
        Text(text, fontSize = 11.sp, color = Color.White, maxLines = 1)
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
