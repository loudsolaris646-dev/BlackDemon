package online.layersync.blackdemon.ui

import android.net.TrafficStats
import android.os.Process
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import online.layersync.blackdemon.Actions
import online.layersync.blackdemon.AppState
import online.layersync.blackdemon.R
import online.layersync.blackdemon.data.*
import online.layersync.blackdemon.vpn.Status
import online.layersync.blackdemon.vpn.VpnInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape

/** Отступ снизу, чтобы последняя карточка не пряталась под панелью вкладок. */
val TabSpace = 100.dp

@Composable
fun Home(s: AppState, v: VpnInfo, a: Actions, modifier: Modifier, open: (Sheet) -> Unit, bell: () -> Unit, updates: () -> Unit) {
    BoxWithConstraints(modifier.statusBarsPadding()) {
        val orb = (maxHeight * 0.29f).coerceIn(168.dp, 236.dp)
        val air = (maxHeight - 600.dp).coerceIn(0.dp, 320.dp)   // на высоком экране кнопка опускается к большому пальцу
        Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Ic(R.drawable.ic_demon, 28.dp, BD.red); Spacer(Modifier.width(9.dp))
                Text("BlackDemon", Modifier.weight(1f), style = Type.head)
                Box(Modifier.size(48.dp).press(onClick = bell).semantics { contentDescription = if (s.unread > 0) "Уведомления, новых: ${s.unread}" else "Уведомления" }.glassCard(24.dp), Alignment.Center) {
                    Ic(R.drawable.ic_bell, 21.dp)
                    if (s.unread > 0) Box(Modifier.align(Alignment.TopEnd).padding(11.dp).size(8.dp).clip(CircleShape).background(BD.red))
                }
            }
            Spacer(Modifier.height(16.dp + air * 0.16f))
            Orb(v.status, orb, a::toggleVpn)
            Spacer(Modifier.height(20.dp))
            AnimatedContent(v.status, transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(120)) }, label = "status") { st ->
                Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(when (st) {
                        Status.OFF -> "VPN выключен"; Status.CONNECTING -> "Подключаемся"; Status.ON -> "Подключено"
                        Status.RECONNECTING -> "Восстанавливаем связь"; Status.NO_NETWORK -> "Нет интернета"
                    }, style = Type.title, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(4.dp))
                    if (st == Status.ON) Uptime(v.since) else Text(when (st) {
                        Status.OFF -> "Нажмите, чтобы включить"; Status.CONNECTING -> "Проверяем, что данные проходят"
                        Status.RECONNECTING -> "Подбираем рабочий маршрут"; else -> "Подключимся сами, когда сеть вернётся"
                    }, style = Type.body, textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.height(18.dp + air * 0.07f))
            if (v.status == Status.ON) { Speed(v); Spacer(Modifier.height(10.dp)) }
            Card {
                val c = s.countries.firstOrNull { it.title == s.place }
                Line(0, if (s.place.isBlank()) "Лучший сервер" else s.place,
                    sub = when { c?.down == true -> "На техобслуживании"; v.status == Status.ON && v.place.isNotBlank() && v.place != s.place -> "Сейчас: ${v.place}"; s.place.isBlank() -> "Выбирается автоматически"; else -> "Выбран вами" },
                    lead = { if (c == null) IconTile(R.drawable.ic_globe) else CodeTile(c.code) }) { open(Sheet.COUNTRIES) }
            }
            Spacer(Modifier.height(10.dp))
            s.update?.let { u ->
                Card { Line(R.drawable.ic_download, "Доступна версия ${u.name}", sub = u.notes.lineSequence().firstOrNull().orEmpty(), onClick = updates) }
                Spacer(Modifier.height(10.dp))
            }
            PlanStrip(s) { open(Sheet.PLANS) }
            Spacer(Modifier.navigationBarsPadding().height(TabSpace))
        }
    }
}

@Composable
private fun PlanStrip(s: AppState, buy: () -> Unit) {
    val acc = s.account
    val (title, sub) = when {
        acc == null -> (if (s.offline) "Нет связи с кабинетом" else "Загружаем подписку") to "VPN работает и без кабинета"
        acc.status == "EXPIRED" -> "Подписка закончилась" to "Продлите, чтобы включить VPN"
        acc.status == "LIMITED" -> "Трафик закончился" to "Продлите, чтобы включить VPN"
        acc.status == "DISABLED" -> "Доступ отключён" to "Напишите в поддержку"
        acc.expireAt <= 0 -> acc.plan.ifBlank { "Подписка активна" } to "Без срока окончания"
        else -> (if (acc.daysLeft == 0) "Последний день подписки" else "Осталось ${days(acc.daysLeft)}") to "до ${dateOf(acc.expireAt)}"
    }
    Card { Line(R.drawable.ic_shield, title, sub, value = if (acc != null && acc.status != "DISABLED") "Продлить" else "", onClick = buy) }
}

/** Кнопка-линза: преломляет свечение фона, при включении загорается красным. */
@Composable
private fun Orb(status: Status, d: androidx.compose.ui.unit.Dp, toggle: () -> Unit) {
    val on by animateFloatAsState(if (status == Status.ON) 1f else 0f, tween(700), label = "on")
    val busy = status == Status.CONNECTING || status == Status.RECONNECTING || status == Status.NO_NETWORK
    val turn = if (busy) rememberInfiniteTransition(label = "turn").animateFloat(0f, 360f, infiniteRepeatable(tween(1_500, easing = LinearEasing)), label = "a") else remember { mutableFloatStateOf(0f) }
    Box(Modifier.size(d).press(onClick = toggle).semantics { contentDescription = if (status == Status.OFF) "Включить VPN" else "Выключить VPN" }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(Brush.radialGradient(0.55f to BD.red.copy(alpha = 0.50f * on), 1f to Color.Transparent, center = center, radius = r * 1.5f), r * 1.5f)
        }
        Box(Modifier.fillMaxSize().liquidGlass(LocalAurora.current, d / 2, blur = 3.dp, tint = Color.White.copy(alpha = 0.04f), bevel = d * 0.26f, bend = d * 0.34f))
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            // Раскалённое ядро внутри стекла
            drawCircle(Brush.radialGradient(0f to Color(0xFFFF6A5E).copy(alpha = on), 0.45f to BD.red.copy(alpha = on), 1f to Color(0xFF8D0F15).copy(alpha = on), center = Offset(center.x, center.y - r * 0.16f), radius = r * 0.86f), r * 0.70f)
            drawCircle(Color.White.copy(alpha = 0.05f * (1 - on)), r * 0.70f)
            drawCircle(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.50f), 0.5f to Color.White.copy(alpha = 0.04f), 1f to Color.White.copy(alpha = 0.16f), startY = center.y - r * 0.7f, endY = center.y + r * 0.7f), r * 0.70f, style = Stroke(1.2.dp.toPx()))
            if (busy) {
                val i = r * 0.15f
                drawArc(Brush.sweepGradient(0f to Color.Transparent, 0.35f to BD.red, 1f to Color.Transparent), turn.value, 110f, false, Offset(i, i), Size(size.width - 2 * i, size.height - 2 * i), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Ic(R.drawable.ic_power, d * 0.27f, Color.White.copy(alpha = if (busy) 0.75f else 1f))
    }
}

@Composable
private fun Uptime(since: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val t = ((now - since) / 1000).coerceAtLeast(0)
    Text("%02d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60), style = Type.body.copy(fontFeatureSettings = "tnum"))
}

@Composable
private fun Speed(v: VpnInfo) {
    var rate by remember { mutableStateOf(0L to 0L) }
    LaunchedEffect(Unit) {
        val uid = Process.myUid()
        var rx = TrafficStats.getUidRxBytes(uid); var tx = TrafficStats.getUidTxBytes(uid)
        while (true) { delay(1_000); val r = TrafficStats.getUidRxBytes(uid); val t = TrafficStats.getUidTxBytes(uid); rate = (r - rx).coerceAtLeast(0) to (t - tx).coerceAtLeast(0); rx = r; tx = t }
    }
    Row(Modifier.fillMaxWidth().glassCard().padding(vertical = 14.dp)) {
        listOf("Загрузка" to bytesOf(rate.first) + "/с", "Отдача" to bytesOf(rate.second) + "/с", "Отклик" to if (v.pingMs > 0) "${v.pingMs} мс" else "…").forEach { (k, x) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text(x, style = Type.item, maxLines = 1); Text(k, style = Type.small) }
        }
    }
}
