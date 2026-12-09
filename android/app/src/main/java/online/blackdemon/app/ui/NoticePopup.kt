package online.blackdemon.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.data.Notice

/**
 * Всплывающие уведомления в режиме онлайн: новое объявление, пока приложение открыто,
 * выезжает сверху поверх любого экрана на 6 с. Нажатие — открыть «Уведомления», ✕ — скрыть.
 * Несколько подряд — показываются по очереди.
 */
@Composable
fun NoticePopupHost(vm: AppViewModel, onOpen: () -> Unit) {
    var cur by remember { mutableStateOf<Notice?>(null) }
    var shown by remember { mutableStateOf(false) }
    val dismiss = remember { Channel<Unit>(Channel.CONFLATED) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        vm.popup.collect { n ->
            dismiss.tryReceive()
            cur = n; shown = true
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            withTimeoutOrNull(6_500) { dismiss.receive() }
            shown = false
            delay(400)
        }
    }
    val n = cur ?: return
    Popup(alignment = Alignment.TopCenter, properties = PopupProperties(focusable = false)) {
        AnimatedVisibility(shown, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            val accent = when (n.level) { "warn" -> BDColors.Orange; "ok" -> Color(0xFF3DDC84); else -> BDColors.Red }
            Row(
                Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth()
                    .glass(RoundedCornerShape(20.dp), strong = true)
                    .clickable { onOpen(); dismiss.trySend(Unit) }
                    .padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) { drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.45f), Color.Transparent))) }
                    Icon(BDIcons.Bell, null, Modifier.size(22.dp), tint = accent)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (n.body.isNotBlank() && n.body != n.title)
                        Text(n.body, color = BDColors.Text2, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp))
                }
                Text("✕", color = BDColors.Text2, fontSize = 16.sp,
                    modifier = Modifier.clickable { dismiss.trySend(Unit) }.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
    }
}

/**
 * Запрос уведомлений: если они выключены — объясняем зачем и просим включить.
 * Android 13+: системный запрос; если пользователь уже отказывал — открываем настройки уведомлений приложения.
 * Не чаще раза в 3 дня, чтобы не надоедать.
 */
@Composable
fun NotificationPermissionAsk() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("bd", Context.MODE_PRIVATE) }
    var show by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && !NotificationManagerCompat.from(ctx).areNotificationsEnabled()) openSettings(ctx)
    }
    LaunchedEffect(Unit) {
        delay(1_800)
        val off = !NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        val last = prefs.getLong("notif_ask_ts", 0)
        if (off && System.currentTimeMillis() - last > 3 * 86_400_000L) show = true
    }
    if (!show) return
    AlertDialog(
        onDismissRequest = { show = false; prefs.edit().putLong("notif_ask_ts", System.currentTimeMillis()).apply() },
        containerColor = BDColors.Sheet,
        title = { Text("🔔 Включите уведомления", fontWeight = FontWeight.Bold) },
        text = {
            Text("Новости и обновления BlackDemon, окончание подписки и сбои серверов будут приходить сразу — " +
                "всплывающим окном, даже когда приложение свёрнуто.", color = BDColors.Text2)
        },
        confirmButton = {
            TextButton(onClick = {
                show = false
                prefs.edit().putLong("notif_ask_ts", System.currentTimeMillis()).apply()
                val asked = prefs.getBoolean("notif_asked", false)
                val needPerm = Build.VERSION.SDK_INT >= 33 &&
                    ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                if (needPerm && !asked) {
                    prefs.edit().putBoolean("notif_asked", true).apply()
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else openSettings(ctx)
            }) { Text("Включить", color = BDColors.Neon, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = { show = false; prefs.edit().putLong("notif_ask_ts", System.currentTimeMillis()).apply() }) {
                Text("Позже", color = BDColors.Text2)
            }
        },
    )
}

private fun openSettings(ctx: Context) {
    val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(i) }.onFailure {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
