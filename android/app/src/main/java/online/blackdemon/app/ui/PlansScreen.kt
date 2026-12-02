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
    Column(Modifier.fillMaxSize()) {
        TopBar("Тарифы", back)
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
                        .clickable { uri.openUri(p.url.ifEmpty { BD.BOT_URL + "?start=buy_${p.code}" }) }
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
                    "Оплата проходит в нашем боте звёздами Telegram. После оплаты подписка продлится автоматически — " +
                        "приложение обновится само.",
                    color = BDColors.Text2, fontSize = 12.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            GradientButton("Открыть бота", Modifier.fillMaxWidth()) { uri.openUri(BD.BOT_URL) }
            Spacer(Modifier.height(24.dp))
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
