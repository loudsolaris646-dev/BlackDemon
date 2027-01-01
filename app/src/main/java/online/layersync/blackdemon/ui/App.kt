package online.layersync.blackdemon.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.collectLatest
import online.layersync.blackdemon.Actions
import online.layersync.blackdemon.AppState
import online.layersync.blackdemon.R
import online.layersync.blackdemon.data.Download
import online.layersync.blackdemon.vpn.Status
import online.layersync.blackdemon.vpn.VpnInfo

enum class Sheet { NONE, COUNTRIES, PLANS, TOPUP, DEVICES, APPS, SETTINGS, HISTORY, KEY }

@Composable
fun BlackDemonApp(s: AppState, v: VpnInfo, a: Actions, messages: Channel<String>, openTab: String = "", startTab: Int = 0, startSheet: Sheet = Sheet.NONE, tabShown: () -> Unit = {}) {
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    var feed by rememberSaveable { mutableIntStateOf(0) }
    var sheet by rememberSaveable { mutableStateOf(startSheet) }
    var toast by remember { mutableStateOf("") }
    LaunchedEffect(openTab) {
        when (openTab) { "news" -> { tab = 1; feed = 0 }; "notices" -> { tab = 1; feed = 1 }; "updates" -> { tab = 1; feed = 2 } }
        if (openTab.isNotBlank()) { sheet = Sheet.NONE; tabShown() }
    }
    LaunchedEffect(messages) { messages.receiveAsFlow().collectLatest { toast = it; delay(3_600); toast = "" } }

    val aurora = rememberBackdrop(); val screen = rememberBackdrop()
    CompositionLocalProvider(LocalAurora provides aurora, LocalScreen provides screen) {
        Box(Modifier.fillMaxSize().background(BD.bg)) {
            Box(Modifier.fillMaxSize().backdropSource(screen)) {
                Aurora(v.status, moving = tab == 0 && sheet == Sheet.NONE, Modifier.fillMaxSize().backdropSource(aurora))
                if (!s.hasKey) Welcome(s, a) { sheet = Sheet.KEY }
                else AnimatedContent(tab, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "tab") { t ->
                    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
                        val m = Modifier.widthIn(max = 560.dp).fillMaxSize()
                        when (t) {
                            0 -> Home(s, v, a, m, open = { sheet = it }, bell = { tab = 1; feed = 1 }, updates = { tab = 1; feed = 2 })
                            1 -> News(s, a, feed, m) { feed = it }
                            2 -> Support(s, a, m)
                            else -> Profile(s, a, m) { sheet = it }
                        }
                    }
                }
            }
            val ime = WindowInsets.isImeVisible()
            if (s.hasKey && !ime) TabBar(tab, s, Modifier.align(Alignment.BottomCenter)) { tab = it }
            Sheets(sheet, s, a, open = { sheet = it }) { sheet = Sheet.NONE }
            KeyQuestion(s, a)
            if (s.mustUpdate) MustUpdate(s, a)
            AnimatedVisibility(toast.isNotBlank(), Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 20.dp, end = 20.dp),
                enter = slideInVertically(spring(0.7f, 400f)) { -it * 2 } + fadeIn(), exit = slideOutVertically { -it * 2 } + fadeOut()) {
                var last by remember { mutableStateOf("") }
                if (toast.isNotBlank()) last = toast
                Text(last, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.liquidGlass(screen, 26.dp, blur = 18.dp, tint = Color(0xFF17141A).copy(alpha = 0.72f)).padding(horizontal = 20.dp, vertical = 14.dp),
                    style = Type.item, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun WindowInsets.Companion.isImeVisible(): Boolean =
    WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

/** Тёмный фон с медленным красным свечением. Ярче, когда VPN включён. Двигается только на главном экране. */
@Composable
private fun Aurora(status: Status, moving: Boolean, modifier: Modifier) {
    val power by animateFloatAsState(when (status) { Status.ON -> 1f; Status.OFF -> 0.42f; else -> 0.68f }, tween(900), label = "power")
    val phase = if (moving && status != Status.OFF) {
        rememberInfiniteTransition(label = "aurora").animateFloat(0f, 1f, infiniteRepeatable(tween(14_000), RepeatMode.Reverse), label = "phase")
    } else remember { mutableFloatStateOf(0.35f) }
    Canvas(modifier) {
        val w = size.width; val h = size.height; val p = phase.value
        drawRect(BD.bg)
        fun blob(x: Float, y: Float, r: Float, c: Color, a: Float) = drawCircle(
            Brush.radialGradient(0f to c.copy(alpha = a), 0.5f to c.copy(alpha = a * 0.38f), 1f to Color.Transparent, center = Offset(w * x, h * y), radius = w * r), w * r, Offset(w * x, h * y))
        blob(0.16f + 0.18f * p, 0.14f, 0.95f, Color(0xFF8E1119), 0.34f + 0.34f * power)
        blob(0.92f - 0.14f * p, 0.36f, 0.80f, Color(0xFFFF2A2E), 0.05f + 0.30f * power)
        blob(0.30f, 0.62f + 0.05f * p, 0.75f, Color(0xFF3B1030), 0.30f + 0.25f * power)
        blob(0.85f, 0.98f, 0.85f, Color(0xFF5A0D14), 0.42f)
    }
}

@Composable
private fun TabBar(tab: Int, s: AppState, modifier: Modifier, onPick: (Int) -> Unit) {
    val items = listOf("Главная" to R.drawable.ic_home, "Новости" to R.drawable.ic_news, "Поддержка" to R.drawable.ic_chat, "Профиль" to R.drawable.ic_user)
    BoxWithConstraints(modifier.navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 10.dp).widthIn(max = 480.dp).fillMaxWidth().height(68.dp)
        .liquidGlass(LocalScreen.current, 34.dp, blur = 7.dp, tint = Color(0xFF17141A).copy(alpha = 0.52f)).padding(5.dp)) {
        val w = maxWidth / items.size
        val x by animateDpAsState(w * tab, spring(0.68f, Spring.StiffnessMediumLow), label = "drop")
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().glassCard(29.dp, strong = true))
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { i, (t, icon) ->
                val dot = i == 1 && (s.unread > 0 || s.update != null)
                Column(Modifier.weight(1f).fillMaxHeight().semantics { selected = i == tab; if (dot) stateDescription = "Есть новое" }.press(role = Role.Tab) { onPick(i) },
                    Arrangement.Center, Alignment.CenterHorizontally) {
                    Box {
                        Ic(icon, 23.dp, if (i == tab) BD.text else BD.soft)
                        if (dot) Box(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-2).dp).size(8.dp).clip(CircleShape).background(BD.red))
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(t, style = Type.tab, color = if (i == tab) BD.text else BD.soft, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Welcome(s: AppState, a: Actions, key: () -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(132.dp).liquidGlass(LocalAurora.current, 44.dp, blur = 4.dp, tint = Color.White.copy(alpha = 0.05f)), Alignment.Center) { Ic(R.drawable.ic_demon, 76.dp, BD.red) }
        Spacer(Modifier.height(30.dp))
        Text("BlackDemon", style = Type.title)
        Spacer(Modifier.height(8.dp))
        Text("Войдите через Telegram. Бот передаст ключ в приложение сам.", style = Type.body, textAlign = TextAlign.Center)
        Spacer(Modifier.weight(1.2f))
        RedButton("Войти через Telegram", enabled = !s.busy, onClick = a::telegram)
        Spacer(Modifier.height(10.dp))
        GlassButton(if (s.busy) "Создаём доступ" else "Попробовать бесплатно", Modifier.fillMaxWidth(), !s.busy, onClick = a::trial)
        Spacer(Modifier.height(10.dp))
        GlassButton("У меня есть ключ", Modifier.fillMaxWidth(), !s.busy, onClick = key)
    }
}

@Composable
private fun KeyQuestion(s: AppState, a: Actions) = GlassSheet(s.pendingKey.isNotBlank(), "Заменить ключ?", { a.acceptKey(false) }) {
    Text("Открыта ссылка с другим ключом BlackDemon. Текущая подписка будет отключена в этом приложении.", Modifier.padding(horizontal = 6.dp), style = Type.body)
    RedButton("Заменить") { a.acceptKey(true) }
    GlassButton("Оставить текущий", Modifier.fillMaxWidth()) { a.acceptKey(false) }
}

@Composable
private fun MustUpdate(s: AppState, a: Actions) = GlassSheet(true, "Нужно обновить приложение", {}) {
    Text("Версия ${s.version} больше не поддерживается.", Modifier.padding(horizontal = 6.dp), style = Type.body)
    UpdateAction(s.download, s.update?.name.orEmpty(), a)
}

@Composable
fun UpdateAction(d: Download, name: String, a: Actions) {
    when (d) {
        is Download.Running -> {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
                    Box(Modifier.fillMaxWidth(d.progress).fillMaxHeight().clip(CircleShape).background(BD.red))
                }
                Text("Загружено ${(d.progress * 100).toInt()}%. При обрыве сети загрузка продолжится с того же места", style = Type.small)
            }
        }
        is Download.Ready -> RedButton("Установить $name", onClick = a::installUpdate)
        else -> {
            if (d is Download.Failed) Text(d.text, style = Type.small, color = BD.bad)
            RedButton(if (d is Download.Failed) "Повторить загрузку" else "Обновить до $name", onClick = a::downloadUpdate)
        }
    }
}
