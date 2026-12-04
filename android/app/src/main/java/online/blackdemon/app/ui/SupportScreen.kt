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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.core.BD
import online.blackdemon.app.data.PanelApi

/**
 * Онлайн-поддержка: чат прямо в приложении. Сообщения уходят в Telegram (@blackdemon_support2),
 * ответы оттуда приходят сюда — опрос каждые 3 с, пока окно открыто.
 */
@Composable
fun SupportScreen(vm: AppViewModel, back: () -> Unit) {
    val sub = vm.subId()
    val msgs = remember { mutableStateListOf<PanelApi.SupportMsg>() }
    var online by remember { mutableStateOf(true) }
    var tgUrl by remember { mutableStateOf(BD.SUPPORT_URL) }
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current

    LaunchedEffect(sub) {
        if (sub == null) return@LaunchedEffect
        while (true) {
            PanelApi.support(sub, msgs.lastOrNull()?.id ?: 0)?.let { st ->
                online = st.online; tgUrl = st.telegram
                val known = msgs.map { it.id }.toSet()
                val fresh = st.messages.filter { it.id !in known }
                if (fresh.isNotEmpty()) { msgs.addAll(fresh); list.animateScrollToItem(msgs.size) }
            }
            delay(3_000)
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Поддержка", back) {
            Text(
                "Telegram", color = BDColors.Neon, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(BDColors.Chip).clickable { uri.openUri(tgUrl) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
        Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (online) Color(0xFF3DDC84) else BDColors.Text2))
            Spacer(Modifier.width(6.dp))
            Text(if (online) "Онлайн · отвечаем в Telegram, ответ придёт сюда" else "Оператор не в сети — напишите в Telegram",
                color = BDColors.Text2, fontSize = 12.sp)
        }

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp), state = list,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp),
        ) {
            item {
                Bubble(false, "Здравствуйте! Опишите проблему — ответим в течение нескольких минут. " +
                    "Можно приложить, какая страна и что не открывается.")
            }
            items(msgs, key = { it.id }) { m -> Bubble(m.mine, m.text, m.atMs) }
            note?.let { item { Text(it, color = BDColors.Text2, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) } }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(26.dp)).background(BDColors.Card).border(1.dp, BDColors.Line, RoundedCornerShape(26.dp))
                .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                if (input.isEmpty()) Text("Сообщение…", color = BDColors.Text2, fontSize = 15.sp)
                BasicTextField(
                    input, { input = it.take(3000) }, maxLines = 5,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(BDColors.Red),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (input.isBlank()) BDColors.Chip else BDColors.Red)
                    .clickable(enabled = input.isNotBlank() && !sending && sub != null) {
                        val t = input.trim(); sending = true; note = null
                        scope.launch {
                            val (ok, msg) = PanelApi.supportSend(sub!!, t)
                            sending = false
                            if (ok) {
                                input = ""
                                PanelApi.support(sub, msgs.lastOrNull()?.id ?: 0)?.messages
                                    ?.filter { m -> msgs.none { it.id == m.id } }?.let { msgs.addAll(it) }
                                list.animateScrollToItem(msgs.size)
                            } else note = msg
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (sending) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                else Icon(Icons.AutoMirrored.Rounded.Send, "Отправить", Modifier.size(18.dp), tint = Color.White)
            }
        }
    }
}

@Composable
private fun Bubble(mine: Boolean, text: String, atMs: Long = 0) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        if (!mine) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(BDColors.Chip), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(14.dp), tint = BDColors.Red)
            }
            Spacer(Modifier.width(6.dp))
        }
        Column(
            Modifier.widthIn(max = 280.dp)
                .clip(RoundedCornerShape(18.dp, 18.dp, if (mine) 4.dp else 18.dp, if (mine) 18.dp else 4.dp))
                .background(if (mine) BDColors.Red else BDColors.CardHi)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(text, color = Color.White, fontSize = 14.sp)
            if (atMs > 0) Text(
                java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(atMs)),
                color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp, modifier = Modifier.align(Alignment.End),
            )
        }
    }
}
