package online.layersync.blackdemon.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import online.layersync.blackdemon.Actions
import online.layersync.blackdemon.AppState
import online.layersync.blackdemon.R
import online.layersync.blackdemon.data.*

@Composable
fun Profile(s: AppState, a: Actions, modifier: Modifier, open: (Sheet) -> Unit) {
    val acc = s.account
    Column(modifier.statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
        Title("Профиль")
        Card(Modifier, 18.dp) {
            Row {
                Column(Modifier.weight(1f)) {
                    Text(acc?.plan?.ifBlank { null } ?: "Подписка", style = Type.head)
                    Text(when {
                        acc == null -> if (s.offline) "Нет связи с кабинетом" else "Загружаем"
                        acc.status == "EXPIRED" -> "Закончилась ${dateOf(acc.expireAt)}"
                        acc.status == "LIMITED" -> "Трафик закончился"
                        acc.status == "DISABLED" -> "Доступ отключён"
                        acc.expireAt <= 0 -> "Без срока окончания"
                        else -> "до ${dateOf(acc.expireAt)} · ${days(acc.daysLeft)}"
                    }, style = Type.small)
                }
                if (acc?.status == "ACTIVE") Text("Активна", style = Type.small, color = BD.good)
            }
            if (acc != null) {
                Spacer(Modifier.height(14.dp))
                if (acc.totalBytes > 0) { Bar(acc.usedBytes.toFloat() / acc.totalBytes); Spacer(Modifier.height(8.dp)) }
                Text(if (acc.totalBytes > 0) "${bytesOf(acc.usedBytes)} из ${bytesOf(acc.totalBytes)}" else "Использовано ${bytesOf(acc.usedBytes)}, лимита нет", style = Type.small)
            }
            Spacer(Modifier.height(16.dp))
            RedButton("Продлить подписку") { open(Sheet.PLANS) }
        }
        if (acc != null && !acc.telegram) Card { Line(R.drawable.ic_telegram, "Привязать Telegram", "Нужен для оплаты и восстановления доступа", onClick = a::telegram) }
        Card {
            Line(R.drawable.ic_cart, "Баланс", "Пополнить", rub(acc?.balance ?: 0)) { open(Sheet.TOPUP) }; Divider()
            Line(R.drawable.ic_refresh, "Автопродление", "Списывать с баланса", trail = { Switch(acc?.autorenew == true, "Автопродление", a::autorenew) }, onClick = null); Divider()
            Line(R.drawable.ic_phone, "Устройства", value = acc?.let { "${it.devices.size}" + if (it.deviceLimit > 0) " из ${it.deviceLimit}" else "" }.orEmpty()) { open(Sheet.DEVICES) }; Divider()
            Line(R.drawable.ic_gift, "Платежи и промокод") { open(Sheet.HISTORY) }
        }
        if (s.usage.any { it.second > 0 }) Usage(s.usage)
        Card {
            Line(R.drawable.ic_settings, "Настройки VPN") { open(Sheet.SETTINGS) }; Divider()
            if (acc?.telegram == true) { Line(R.drawable.ic_telegram, "Telegram привязан", "Открыть бота", onClick = a::telegram); Divider() }
            s.config?.tosUrl?.takeIf { it.startsWith("https://") }?.let { Line(R.drawable.ic_news, "Условия сервиса") { a.open(it) }; Divider() }
            Line(R.drawable.ic_key, "Сменить ключ") { open(Sheet.KEY) }
        }
        Text("BlackDemon ${s.version}", Modifier.align(Alignment.CenterHorizontally).padding(8.dp), style = Type.small)
        Spacer(Modifier.navigationBarsPadding().height(TabSpace))
    }
}

@Composable
private fun Bar(k: Float) = Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
    Box(Modifier.fillMaxWidth(k.coerceIn(0.02f, 1f)).fillMaxHeight().clip(CircleShape).background(if (k > 0.9f) BD.red else BD.text))
}

@Composable
private fun Usage(items: List<Pair<String, Long>>) = Card(Modifier, 18.dp) {
    val max = items.maxOf { it.second }.coerceAtLeast(1)
    Row { Text("Трафик за 14 дней", Modifier.weight(1f), style = Type.item); Text(bytesOf(items.sumOf { it.second }), style = Type.body) }
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth().height(72.dp).semantics { contentDescription = "Всего ${bytesOf(items.sumOf { it.second })}" }, Arrangement.spacedBy(5.dp), Alignment.Bottom) {
        items.forEachIndexed { i, x ->
            Box(Modifier.weight(1f).fillMaxHeight((x.second.toFloat() / max).coerceIn(0.05f, 1f)).clip(RoundedCornerShape(5.dp))
                .background(if (i == items.lastIndex) Brush.verticalGradient(listOf(BD.text, BD.soft)) else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), Color.White.copy(alpha = 0.16f)))))
        }
    }
    Spacer(Modifier.height(8.dp))
    Row { Text(short(items.first().first), Modifier.weight(1f), style = Type.small); Text("сегодня", style = Type.small) }
}
private fun short(d: String) = d.split('-').let { if (it.size == 3) "${it[2]}.${it[1]}" else d }

private fun providerName(p: String) = when (p.lowercase()) {
    "yookassa" -> "ЮKassa"; "sbp" -> "СБП"; "cryptopay", "cryptobot" -> "CryptoBot"; "stars" -> "Telegram Stars"; "platega" -> "Platega"; else -> p.replaceFirstChar { it.uppercase() }
}

@Composable
fun Sheets(sheet: Sheet, s: AppState, a: Actions, open: (Sheet) -> Unit, close: () -> Unit) {
    GlassSheet(sheet == Sheet.COUNTRIES, "Страна", close) {
        Card {
            Line(R.drawable.ic_globe, "Лучший сервер", "Выбирается под вашу сеть", trail = { Tick(s.place.isBlank()) }) { a.pickCountry(""); close() }
            s.countries.forEach { c ->
                Divider()
                Line(0, c.title, if (c.down) "На техобслуживании" else "", lead = { CodeTile(c.code) }, trail = { Tick(s.place == c.title) },
                    onClick = if (c.down) null else ({ a.pickCountry(c.title); close() }))
            }
        }
        Text("Если выбранная страна не отвечает, приложение временно подключится к другой.", Modifier.padding(horizontal = 6.dp), style = Type.small)
    }
    GlassSheet(sheet == Sheet.PLANS, "Продлить подписку", close) { PlansSheet(s, a, open) }
    GlassSheet(sheet == Sheet.TOPUP, "Пополнить баланс", close) { Topup(s, a) }
    GlassSheet(sheet == Sheet.DEVICES, "Устройства", close) {
        val d = s.account?.devices.orEmpty()
        if (d.isEmpty()) Text("Устройства появятся после первого подключения.", Modifier.padding(6.dp), style = Type.body)
        else Card { d.forEachIndexed { i, x ->
            if (i > 0) Divider()
            Line(R.drawable.ic_phone, x.model, listOf(x.os, "был ${dateOf(x.last)}").filter { it.isNotBlank() }.joinToString(" · "), trail = {
                Box(Modifier.size(48.dp).press(!s.busy) { a.removeDevice(x) }.semantics { contentDescription = "Удалить ${x.model}" }, Alignment.Center) { Ic(R.drawable.ic_close, 18.dp, BD.bad) }
            }, onClick = null)
        } }
    }
    GlassSheet(sheet == Sheet.HISTORY, "Платежи и промокод", close) {
        var code by rememberSaveable { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(code, "Промокод", Modifier.weight(1f)) { code = it.take(40) }; Spacer(Modifier.width(8.dp))
            GlassButton("Применить", enabled = code.isNotBlank() && !s.busy) { a.promo(code) { code = "" } }
        }
        if (s.history.isEmpty()) Text("Платежей пока нет.", Modifier.padding(6.dp), style = Type.body)
        else Card { s.history.forEachIndexed { i, p ->
            if (i > 0) Divider()
            Line(if (p.paid) R.drawable.ic_check else R.drawable.ic_refresh, p.title, dateOf(p.ts), rub(p.amount), onClick = null)
        } }
    }
    GlassSheet(sheet == Sheet.KEY, "Ключ доступа", close) {
        var key by rememberSaveable { mutableStateOf("") }
        Text("Вставьте ссылку подписки из бота или с сайта.", Modifier.padding(horizontal = 6.dp), style = Type.body)
        Field(key, "https://sub.layersync.online/…") { key = it.trim().take(300) }
        if (key.isBlank()) RedButton("Вставить из буфера") { a.paste(); close() } else RedButton("Добавить") { a.addKey(key); key = ""; close() }
        if (s.hasKey) GlassButton("Выйти на этом устройстве", Modifier.fillMaxWidth(), icon = R.drawable.ic_logout) { a.logout(); close() }
    }
    GlassSheet(sheet == Sheet.SETTINGS, "Настройки VPN", close) {
        Card {
            Line(R.drawable.ic_shield, "Российские сайты напрямую", "Банки, Госуслуги и доставка открываются без VPN", trail = { Switch(s.ruDirect, "Российские сайты напрямую", a::ruDirect) }, onClick = null); Divider()
            Line(R.drawable.ic_apps, "Приложения", when (s.appMode) { "bypass" -> "Без VPN: ${s.bypass.size}"; "only" -> "Только через VPN: ${s.only.size}"; else -> "VPN для всех приложений" }) { open(Sheet.APPS) }
        }
        Label("Чтобы связь не пропадала")
        Card {
            Line(R.drawable.ic_battery, "Работа в фоне", "Разрешите BlackDemon не экономить батарею", onClick = a::battery); Divider()
            Line(R.drawable.ic_power, "Постоянный VPN", "Включится сам после перезагрузки", onClick = a::vpnSettings)
        }
        GlassButton("Отправить отчёт о связи", Modifier.fillMaxWidth(), !s.busy, onClick = a::diagnostics)
    }
    GlassSheet(sheet == Sheet.APPS, "Приложения", close, scroll = false) { AppsSheet(s, a) }
}

@Composable
private fun Tick(on: Boolean) { if (on) Ic(R.drawable.ic_check, 20.dp, BD.good, "Выбрано") }

@Composable
private fun PlansSheet(s: AppState, a: Actions, open: (Sheet) -> Unit) {
    val plans = s.plans?.items.orEmpty(); val prov = s.plans?.providers.orEmpty()
    if (s.account?.telegram == false) {
        Text("Сначала привяжите Telegram: так платёж и доступ не потеряются.", Modifier.padding(horizontal = 6.dp), style = Type.body)
        RedButton("Привязать Telegram", onClick = a::telegram); return
    }
    if (plans.isEmpty()) { Text("Тарифы не загрузились.", Modifier.padding(horizontal = 6.dp), style = Type.body); GlassButton("Повторить", Modifier.fillMaxWidth(), onClick = a::refresh); return }
    var id by rememberSaveable { mutableStateOf(plans.first().id) }
    var pay by rememberSaveable { mutableStateOf(prov.firstOrNull().orEmpty()) }
    val p = plans.firstOrNull { it.id == id } ?: plans.first()
    val balance = s.account?.balance ?: 0
    plans.forEach { x ->
        Row(Modifier.fillMaxWidth().semantics { selected = x == p }.press { id = x.id }.glassCard(24.dp, strong = x == p).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).clip(CircleShape).background(if (x == p) BD.text else Color.White.copy(alpha = 0.14f)), Alignment.Center) { if (x == p) Ic(R.drawable.ic_check, 14.dp, BD.bg) }
            Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                Text(x.title, style = Type.item)
                Text(listOf(days(x.days), if (x.devices > 0) plural(x.devices, "устройство", "устройства", "устройств") else "", if (x.trafficGb > 0) "${x.trafficGb} ГБ" else "без лимита").filter { it.isNotBlank() }.joinToString(" · "), style = Type.small)
            }
            Text(rub(x.price), style = Type.item)
        }
    }
    if (prov.size > 1 && balance < p.price) Segments(prov.map { providerName(it) }, prov.indexOf(pay).coerceAtLeast(0)) { pay = prov[it] }
    when {
        balance >= p.price -> { RedButton("Оплатить с баланса ${rub(p.price)}", enabled = !s.busy) { a.buy(p, true, "") }; if (prov.isNotEmpty()) GlassButton("Оплатить картой или переводом", Modifier.fillMaxWidth(), !s.busy) { a.buy(p, false, pay) } }
        prov.isNotEmpty() -> RedButton("Перейти к оплате ${rub(p.price)}", enabled = !s.busy) { a.buy(p, false, pay) }
        else -> { Text("Оплата в приложении сейчас недоступна. Продлить можно в боте.", Modifier.padding(horizontal = 6.dp), style = Type.body); RedButton("Открыть бота", onClick = a::telegram) }
    }
    if (balance > 0) Text("На балансе ${rub(balance)}", Modifier.padding(horizontal = 6.dp), style = Type.small)
}

@Composable
private fun Topup(s: AppState, a: Actions) {
    var sum by rememberSaveable { mutableStateOf("300") }
    val lo = s.config?.topupMin ?: 50; val hi = s.config?.topupMax ?: 50_000; val n = sum.toIntOrNull() ?: 0
    val prov = s.config?.providers ?: s.plans?.providers.orEmpty()
    var pay by rememberSaveable { mutableStateOf(prov.firstOrNull().orEmpty()) }
    if (s.account?.telegram == false) { Text("Для оплаты привяжите Telegram.", Modifier.padding(horizontal = 6.dp), style = Type.body); RedButton("Привязать Telegram", onClick = a::telegram); return }
    Text("Сейчас на балансе ${rub(s.account?.balance ?: 0)}", Modifier.padding(horizontal = 6.dp), style = Type.body)
    Field(sum, "Сумма, ₽", keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)) { v -> sum = v.filter { it.isDigit() }.take(6) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(300, 500, 1000).forEach { x -> GlassButton(rub(x), Modifier.weight(1f)) { sum = "$x" } } }
    if (prov.size > 1) Segments(prov.map { providerName(it) }, prov.indexOf(pay).coerceAtLeast(0)) { pay = prov[it] }
    if (n !in lo..hi) Text("От ${rub(lo)} до ${rub(hi)}", Modifier.padding(horizontal = 6.dp), style = Type.small)
    if (prov.isEmpty()) Text("Оплата временно недоступна.", Modifier.padding(horizontal = 6.dp), style = Type.small)
    RedButton("Перейти к оплате", enabled = n in lo..hi && prov.isNotEmpty() && !s.busy) { a.topup(n, pay) }
}

@Composable
private fun ColumnScope.AppsSheet(s: AppState, a: Actions) {
    LaunchedEffect(Unit) { a.loadApps() }
    var q by rememberSaveable { mutableStateOf("") }
    val modes = listOf("off", "bypass", "only")
    Segments(listOf("Все", "Кроме", "Только"), modes.indexOf(s.appMode).coerceAtLeast(0)) { a.appMode(modes[it]) }
    Text(when (s.appMode) { "bypass" -> "Отмеченные приложения работают без VPN."; "only" -> "Через VPN работают только отмеченные приложения."; else -> "Через VPN работают все приложения." }, Modifier.padding(horizontal = 6.dp), style = Type.small)
    if (s.appMode == "off") return
    val picked = if (s.appMode == "only") s.only else s.bypass
    Field(q, "Найти приложение") { q = it }
    LazyColumn(Modifier.fillMaxWidth().weight(1f, false).glassCard()) {
        if (s.apps.isEmpty()) item { Text("Загружаем список", Modifier.padding(18.dp), style = Type.body) }
        items(s.apps.filter { q.isBlank() || it.label.contains(q, true) }, { it.pkg }) { x ->
            Line(R.drawable.ic_apps, x.label, lead = { x.icon?.let { Image(it, null, Modifier.size(40.dp).clip(RoundedCornerShape(11.dp))) } ?: IconTile(R.drawable.ic_apps) },
                trail = { Switch(x.pkg in picked, x.label) { a.toggleApp(x.pkg) } }, onClick = null)
        }
    }
}
