package online.blackdemon.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.BuildConfig
import online.blackdemon.app.UiState
import online.blackdemon.app.core.BD
import online.blackdemon.app.core.groupFlag
import online.blackdemon.app.core.groupTitle

private val Card = Color(0xFF0E0B0D)
private val CardLine = Color(0x1FFFFFFF)
private val Muted = Color(0xFFA9A4AA)

/** Страны из подписки: живой пинг, онлайн и доступность из панели. Лучшая выбирается сама. */
@Composable
fun CountriesSheet(s: UiState, vm: AppViewModel, close: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var onlyOk by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(s.selected) }
    fun ok(g: String) = s.nodeStats[if (g == "wl") "WL" else g.removePrefix("c-")]?.available != false && (!s.pings.containsKey(g) || s.pings[g] != null)
    val groups = s.groups
        .filter { query.isBlank() || groupTitle(it).contains(query.trim(), ignoreCase = true) }
        .filter { !onlyOk || ok(it) }
        .sortedBy { g -> if (ok(g)) (s.pings[g] ?: 99_999) else 999_999 }
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text("Серверы", fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
        // поиск
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF120A0C))
                .border(1.dp, Color(0x33E11D2E), RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = BDColors.Text2)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Поиск серверов…", color = BDColors.Text2, fontSize = 14.sp)
                androidx.compose.foundation.text.BasicTextField(
                    query, { query = it }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(BDColors.Red), modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        // фильтр
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip("Все", !onlyOk) { onlyOk = false }
            FilterChip("Доступные", onlyOk) { onlyOk = true }
        }
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp, bottom = 8.dp)) {
            items(groups, key = { it }) { g ->
                val sel = g == pick
                val good = ok(g)
                val stat = s.nodeStats[if (g == "wl") "WL" else g.removePrefix("c-")]
                Box {
                    Row(
                        Modifier.fillMaxWidth().alpha(if (good) 1f else 0.5f).clip(RoundedCornerShape(18.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFF140A0D), if (sel) Color(0xFF2A0A12) else Color(0xFF0C0809))))
                            .border(if (sel) 1.5.dp else 1.dp, if (sel) BDColors.Red else Color(0x26E11D2E), RoundedCornerShape(18.dp))
                            // нажал страну — сразу подключаемся; протокол подбирается автоматически
                            .clickable(enabled = good) {
                                pick = g; close()
                                if (g != s.selected || !s.connected) vm.chooseCountry(g)
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(width = 40.dp, height = 30.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1416)),
                            contentAlignment = Alignment.Center) { Text(groupFlag(g), fontSize = 22.sp) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(groupTitle(g), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                            Text(
                                when { !good -> "недоступна"; g == "wl" -> "для белых списков"; else -> stat?.let { "${it.online} онлайн" } ?: "" },
                                color = BDColors.Text2, fontSize = 12.sp,
                            )
                        }
                        SignalBars(s.pings[g])
                        Text(s.pings[g]?.let { " $it ms" } ?: " — ms", color = Color.White, fontSize = 12.sp)
                        Box(Modifier.padding(horizontal = 10.dp).width(1.dp).height(22.dp).background(Color(0x22FFFFFF)))
                        Box(Modifier.size(22.dp).clip(CircleShape).background(if (sel) BDColors.Red else Color.Transparent)
                            .border(1.5.dp, if (sel) BDColors.Red else BDColors.Text2, CircleShape), contentAlignment = Alignment.Center) {
                            if (sel) Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (g == s.best && good) Text(
                        "Рекомендуемый", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = (-44).dp, y = (-8).dp)
                            .clip(RoundedCornerShape(10.dp)).background(Color(0xFF3A0A14)).border(1.dp, BDColors.Red, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
        // подключиться
        Box(
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 18.dp).height(52.dp).clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF3A0A14), Color(0xFF14070A))))
                .border(1.5.dp, BDColors.Red, RoundedCornerShape(26.dp))
                .clickable { close(); vm.unpin(); if (!s.connected) vm.toggle() },
            contentAlignment = Alignment.Center,
        ) { Text("⚡ Лучший сервер автоматически", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun FilterChip(label: String, sel: Boolean, onClick: () -> Unit) {
    Text(
        label, color = Color.White, fontSize = 13.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(18.dp))
            .background(if (sel) Brush.verticalGradient(listOf(Color(0xFFB3141F), Color(0xFF7A0A1A))) else Brush.verticalGradient(listOf(Color(0xFF140A0D), Color(0xFF0C0809))))
            .border(1.dp, if (sel) BDColors.Red else Color(0x33E11D2E), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp),
    )
}

fun fmtSpeed(bps: Long): String = when {
    bps < 1024 * 1024 -> "%.1f КБ/с".format(bps / 1024.0)
    else -> "%.1f МБ/с".format(bps / 1_048_576.0)
}

/** Включение White list: какой трафик пускать через мост. */
@Composable
fun WlRouteDialog(current: String, onPick: (String) -> Unit, onApps: () -> Unit, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(BDColors.Sheet).border(1.dp, CardLine, RoundedCornerShape(24.dp)).padding(16.dp)) {
            Text("Белые списки", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Сервер bs.blackdemon.online — для мобильного интернета в режиме белых списков. Что пускать через него?",
                color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            WlOption("Весь трафик", "Всё, кроме российских сайтов — через мост", current == "all") { onPick("all") }
            WlOption("Только заблокированное", "Мессенджеры, соцсети и закрытые сайты; остальное напрямую — экономит трафик", current == "blocked") { onPick("blocked") }
            WlOption("Выбрать приложения", "Какие приложения идут мимо VPN", false, onApps)
        }
    }
}

@Composable
private fun WlOption(title: String, sub: String, sel: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(16.dp))
            .background(if (sel) BDColors.Red.copy(alpha = 0.12f) else Card)
            .border(1.dp, if (sel) BDColors.Red else CardLine, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = Muted, fontSize = 11.sp)
        }
    }
}
