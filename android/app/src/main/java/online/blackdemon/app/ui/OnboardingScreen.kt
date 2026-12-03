package online.blackdemon.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.UiState
import online.blackdemon.app.core.BD

/** Первый запуск: ключ приходит из бота (deep link) или вставляется из буфера. */
@Composable
fun OnboardingScreen(s: UiState, vm: AppViewModel) {
    val clipboard = LocalClipboardManager.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var pasteError by remember { mutableStateOf<String?>(null) }
    var manual by remember { mutableStateOf("") }
    // Ключ уже скопирован из бота — подхватываем сам, без нажатий (при открытии и при возврате в приложение)
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var lastClip by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val t = runCatching { clipboard.getText()?.text }.getOrNull()
                if (t != null && t != lastClip && online.blackdemon.app.core.SubLink.parse(t) != null && !s.busy) {
                    lastClip = t
                    scope.launch { pasteError = vm.importKey(t) }
                }
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Spacer(Modifier.weight(1f))
        Wordmark()
        Spacer(Modifier.height(8.dp))
        Text(
            "Быстрый VPN в одно касание.\nСтрана и протокол выбираются автоматически.",
            textAlign = TextAlign.Center, color = BDColors.Text2, fontSize = 15.sp,
        )
        Spacer(Modifier.weight(1f))
        GradientButton("Получить ключ в Telegram", Modifier.fillMaxWidth()) { uri.openUri(BD.MINIAPP) }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = {
                scope.launch { pasteError = vm.importKey(clipboard.getText()?.text) }
            },
            enabled = !s.busy,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.5.dp, BDColors.CardHi),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
        ) {
            if (s.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Icon(Icons.Outlined.ContentPaste, null)
            Text("  Вставить ключ из буфера", fontSize = 16.sp)
        }
        Spacer(Modifier.height(12.dp))
        // запасной путь: вставить ключ вручную (если буфер недоступен)
        androidx.compose.material3.OutlinedTextField(
            manual, { manual = it; pasteError = null }, Modifier.fillMaxWidth(),
            singleLine = true, placeholder = { Text("или вставьте ссылку сюда", color = BDColors.Text2) },
            shape = RoundedCornerShape(16.dp),
            trailingIcon = {
                if (manual.isNotBlank()) androidx.compose.material3.TextButton(
                    onClick = { scope.launch { pasteError = vm.importKey(manual) } }, enabled = !s.busy,
                ) { Text("Добавить") }
            },
        )
        (pasteError ?: s.error)?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = BDColors.Orange, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "В боте нажмите «Открыть в BlackDemon» — ключ добавится сам",
            color = BDColors.Text2, fontSize = 12.sp, textAlign = TextAlign.Center,
        )
    }
}
