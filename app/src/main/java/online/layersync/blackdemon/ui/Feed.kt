package online.layersync.blackdemon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import online.layersync.blackdemon.Actions
import online.layersync.blackdemon.AppState
import online.layersync.blackdemon.R
import online.layersync.blackdemon.data.*

@Composable
fun News(s: AppState, a: Actions, feed: Int, modifier: Modifier, onFeed: (Int) -> Unit) {
    // Точка «новое» гаснет после того, как раздел увидели
    LaunchedEffect(feed, s.news, s.notices) { delay(1_200); if (feed == 0) a.seenNews() else if (feed == 1) a.seenNotices() }
    val newsNew = s.news.any { it.id > s.newsSeen }; val noticeNew = s.notices.any { it.id > s.noticeSeen }
    LazyColumn(modifier.statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = TabSpace + 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Title("Новости") { RefreshButton(s.loading, a::refresh) } }
        item { Segments(listOf("Новости", "Уведомления", "Обновления"), feed, when { s.update != null && feed != 2 -> 2; noticeNew && feed != 1 -> 1; newsNew && feed != 0 -> 0; else -> -1 }, onFeed) }
        when (feed) {
            0 -> if (s.news.isEmpty()) item { Empty(R.drawable.ic_news, "Новостей пока нет", "Здесь появятся сообщения о серверах и сервисе") }
                 else items(s.news, { it.id }) { n ->
                     Card(Modifier, 18.dp) {
                         Row(verticalAlignment = Alignment.CenterVertically) {
                             Text(dateOf(n.ts), Modifier.weight(1f), style = Type.small)
                             if (n.pinned) Text("Закреплено", style = Type.small, color = BD.text)
                             else if (n.id > s.newsSeen) Box(Modifier.size(8.dp).clip(CircleShape).background(BD.red))
                         }
                         Spacer(Modifier.height(6.dp))
                         if (n.title.isNotBlank()) { Text(n.title, style = Type.head); Spacer(Modifier.height(4.dp)) }
                         Text(n.text, style = Type.body)
                         if (n.url.isNotBlank()) { Spacer(Modifier.height(12.dp)); GlassButton("Подробнее", Modifier.fillMaxWidth()) { a.open(n.url) } }
                     }
                 }
            1 -> if (s.notices.isEmpty()) item { Empty(R.drawable.ic_bell, "Уведомлений нет", "Сообщим об оплате, сроке подписки и ответе поддержки") }
                 else items(s.notices, { it.id }) { n ->
                     Card(Modifier, 18.dp) {
                         Row { Text(n.title, Modifier.weight(1f), style = Type.item); if (n.id > s.noticeSeen) Box(Modifier.padding(top = 7.dp).size(8.dp).clip(CircleShape).background(BD.red)) }
                         if (n.body.isNotBlank() && n.body != n.title) Text(n.body, style = Type.body)
                         Spacer(Modifier.height(4.dp)); Text(timeOf(n.ts), style = Type.small)
                     }
                 }
            else -> item { Updates(s, a) }
        }
    }
}

@Composable
private fun Updates(s: AppState, a: Actions) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val u = s.update
    Card(Modifier, 18.dp) {
        Text(if (u != null) "Версия ${u.name}" else "Установлена последняя версия", style = Type.head)
        Text(listOf(u?.released?.split('-')?.reversed()?.joinToString("."), u?.size?.takeIf { it > 0 }?.let { bytesOf(it) }).filterNot { it.isNullOrBlank() }.joinToString(" · ").ifBlank { "BlackDemon ${s.version}" }, style = Type.small)
        if (u != null) {
            if (u.notes.isNotBlank()) { Spacer(Modifier.height(10.dp)); Text(u.notes, style = Type.body) }
            Spacer(Modifier.height(16.dp)); UpdateAction(s.download, u.name, a)
            Spacer(Modifier.height(10.dp)); Text("Сейчас установлена ${s.version}. Перед установкой проверяются подпись и контрольная сумма.", style = Type.small)
        } else { Spacer(Modifier.height(16.dp)); GlassButton(if (s.checking) "Проверяем" else "Проверить обновления", Modifier.fillMaxWidth(), !s.checking, R.drawable.ic_refresh, a::checkUpdate) }
    }
}

@Composable
private fun RefreshButton(loading: Boolean, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).press(!loading, onClick = onClick).semantics { contentDescription = "Обновить" }.glassCard(24.dp), Alignment.Center) { Ic(R.drawable.ic_refresh, 20.dp, if (loading) BD.muted else BD.text) }

@Composable
fun Support(s: AppState, a: Actions, modifier: Modifier) {
    var text by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { while (true) { a.loadChat(); delay(12_000) } }
    val list = rememberLazyListState()
    val msgs = s.chat?.items.orEmpty()
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) list.animateScrollToItem(0) }
    val ime = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(modifier.statusBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        Title("Поддержка") {
            Box(Modifier.size(48.dp).press { a.open(s.config?.supportUrl?.ifBlank { null } ?: Config.SUPPORT) }.semantics { contentDescription = "Открыть поддержку в Telegram" }.glassCard(24.dp), Alignment.Center) { Ic(R.drawable.ic_telegram, 20.dp) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (s.chat?.online == true) BD.good else BD.muted)); Spacer(Modifier.width(8.dp))
            Text(if (s.chat?.online == true) "Оператор в сети" else s.chat?.eta?.ifBlank { null } ?: "Ответим здесь и пришлём уведомление", style = Type.small)
        }
        if (msgs.isEmpty()) Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Center) {
            Empty(R.drawable.ic_chat, "Чем помочь?", "Опишите проблему. Если пропадает связь, отправьте отчёт: он покажет оператору сеть и состояние VPN")
            GlassButton("Отправить отчёт о связи", Modifier.align(Alignment.CenterHorizontally), !s.busy, onClick = a::diagnostics)
        } else LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(vertical = 14.dp), reverseLayout = true, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
            items(msgs.asReversed(), { it.id }) { m -> Bubble(m) }
        }
        Row(Modifier.padding(top = 8.dp, bottom = 10.dp).then(if (ime) Modifier else Modifier.navigationBarsPadding().padding(bottom = 78.dp)), verticalAlignment = Alignment.Bottom) {
            Field(text, "Сообщение", Modifier.weight(1f), KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), lines = 5) { text = it.take(2000) }
            Spacer(Modifier.width(8.dp))
            val can = text.isNotBlank() && !s.sending
            Box(Modifier.size(52.dp).press(can) { a.send(text) { text = "" } }.semantics { contentDescription = "Отправить" }.clip(CircleShape).background(if (can) BD.red else Color.White.copy(alpha = 0.10f)), Alignment.Center) { Ic(R.drawable.ic_send, 22.dp, if (can) Color.White else BD.muted) }
        }
    }
}

@Composable
private fun Bubble(m: ChatMsg) = Box(Modifier.fillMaxWidth(), if (m.mine) Alignment.CenterEnd else Alignment.CenterStart) {
    val shape = if (m.mine) RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp) else RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp)
    Column(Modifier.widthIn(max = 300.dp).clip(shape).background(if (m.mine) BD.deep.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.11f)).padding(horizontal = 15.dp, vertical = 10.dp)) {
        Text(m.text, style = Type.body, color = BD.text); Text(timeOf(m.ts), style = Type.small, color = if (m.mine) Color(0xFFE8B9BC) else BD.muted)
    }
}
