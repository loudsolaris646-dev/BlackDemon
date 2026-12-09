package online.blackdemon.app.ui

import androidx.compose.ui.draw.blur
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.background
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import androidx.compose.material3.Text
import online.blackdemon.app.AppViewModel

enum class Screen { HOME, PLANS, ACCOUNT, NOTICES, SETTINGS, ROUTING, APPS, SUPPORT, PREFS, DIAG, PROTECT, TRAFFIC }


class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    private val vpnLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.onVpnPermission(it.resultCode == RESULT_OK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { vm.vpnPermission.collect { vpnLauncher.launch(it) } }
        }
        setContent { BlackDemonTheme { AppRoot(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    /** blackdemon://import/<id> и https://app.layersync.online/import/<id> (и прежний app.blackdemon.online) */
    private fun handleIntent(i: Intent?) {
        i?.getStringExtra("open")?.let { vm.openRequest.tryEmit(it); i.removeExtra("open") }
        val uri = i?.data ?: return
        vm.importFromLink(uri.toString())
        i.data = null
    }
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val s by vm.ui.collectAsStateWithLifecycle()
    // стек экранов: «Назад» возвращает туда, откуда пришли (например, «Приложения» — на главную)
    var stack by rememberSaveable { mutableStateOf(listOf(Screen.HOME.name)) }
    val screen = Screen.valueOf(stack.last())
    val open: (Screen) -> Unit = { sc -> if (sc == Screen.HOME) stack = listOf(Screen.HOME.name) else if (sc != screen) stack = stack + sc.name }
    val back: () -> Unit = {
        if (screen == Screen.NOTICES) vm.markNoticesRead()
        if (stack.size > 1) stack = stack.dropLast(1)
    }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.toast.collect { snack.showSnackbar(it) } }
    // нажали на системное уведомление — сразу в «Уведомления»
    LaunchedEffect(Unit) {
        vm.openRequest.collect { if (it == "notices") { open(Screen.NOTICES); vm.openRequest.resetReplayCache() } }
    }
    BackHandler(enabled = false) { back() }

    // Скопировали новую ссылку подписки (например, из бота после продления) — предлагаем заменить ключ
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var offered by rememberSaveable { mutableStateOf("") }
    var newKey by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.DisposableEffect(owner, s.hasKey, s.subUrl) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e != androidx.lifecycle.Lifecycle.Event.ON_RESUME || !s.hasKey) return@LifecycleEventObserver
            val t = runCatching { clipboard.getText()?.text }.getOrNull() ?: return@LifecycleEventObserver
            val l = online.blackdemon.app.core.SubLink.parse(t) ?: return@LifecycleEventObserver
            if (l.url != s.subUrl && l.url != offered) { offered = l.url; newKey = t }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    newKey?.let { k ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { newKey = null },
            title = { Text("Новая ссылка подписки") },
            text = { Text("В буфере обмена ссылка подписки, отличная от текущей. Заменить ключ в приложении?") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    newKey = null
                    scope.launch { vm.importKey(k)?.let { msg -> snack.showSnackbar(msg) } }
                }) { Text("Заменить") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { newKey = null }) { Text("Оставить") } },
        )
    }
    // фирменная заставка при запуске: глаз демона открывается и гаснет (0,9 с)
    var intro by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(900); intro = false }
    Box(Modifier.fillMaxSize()) {
    GlassBackground {
            Scaffold(snackbarHost = { SnackbarHost(snack) }, containerColor = Color.Transparent, contentColor = Color.White) { pad ->
                Box(Modifier.fillMaxSize().padding(pad)) {
                    when {
                        !s.ready -> Unit
                        !s.hasKey -> OnboardingScreen(s, vm)
                        else -> {
                            // Главный экран всегда под рукой; разделы открываются поверх — всплывающим окном
                            val homeBlur by androidx.compose.animation.core.animateFloatAsState(
                            if (screen != Screen.HOME) 14f else 0f, androidx.compose.animation.core.tween(300), label = "homeBlur")
                        Box(Modifier.fillMaxSize().blur(homeBlur.dp)) { HomeScreen3(s, vm, open) }
                            if (screen != Screen.HOME) PopupSheet(onClose = {
                                if (screen == Screen.NOTICES) vm.markNoticesRead()
                                stack = listOf(Screen.HOME.name)
                            }, onBack = back) {
                                AnimatedContent(screen, label = "screen") { sc ->
                                    when (sc) {
                                        Screen.HOME -> Unit
                                        Screen.PLANS -> PlansScreen(s, vm, back)
                                        Screen.ACCOUNT -> AccountScreen(s, vm, openPlans = { open(Screen.PLANS) }, back = back)
                                        Screen.NOTICES -> NotificationsScreen(s, vm, back = back)
                                        Screen.SETTINGS -> SettingsScreen(s, vm, open = open, back = back)
                                        Screen.ROUTING -> RoutingScreen(s, vm, open = open, back = back)
                                        Screen.APPS -> AppsScreen(s, vm, back = back)
                                        Screen.SUPPORT -> SupportScreen(vm, back)
                                        Screen.PREFS -> PrefsScreen(s, vm, open = open, back = back)
                                        Screen.DIAG -> DiagScreen(vm, back)
                                        Screen.PROTECT -> ProtectScreen(s, vm, open, back)
                                        Screen.TRAFFIC -> TrafficScreen(s, open, back)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // всплывающие уведомления в режиме онлайн и запрос разрешения на уведомления
        if (s.ready && s.hasKey && !intro) {
            NoticePopupHost(vm) { open(Screen.NOTICES) }
            NotificationPermissionAsk()
        }
        androidx.compose.animation.AnimatedVisibility(intro, enter = androidx.compose.animation.EnterTransition.None,
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(450))) { IntroSplash() }
    }
}


/**
 * Всплывающее окно для разделов меню: выезжает снизу на ~90% экрана, смахивается вниз,
 * «Назад» внутри возвращает на предыдущий раздел, с первого — закрывает окно.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PopupSheet(onClose: () -> Unit, onBack: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BDColors.Sheet,
        contentColor = Color.White,
        scrimColor = Color(0xB3000000),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        dragHandle = {
            Box(Modifier.padding(top = 8.dp, bottom = 2.dp).size(width = 36.dp, height = 4.dp)
                .background(Color(0x40FFFFFF), androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
        },
        properties = androidx.compose.material3.ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        BackHandler { onBack() }
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) { SheetSmoke(); Compact { content() } }
    }
}

/** Компактный режим: всё в окне чуть мельче — меньше прокрутки, больше видно сразу. */
@Composable
fun Compact(scale: Float = 0.92f, content: @Composable () -> Unit) {
    val d = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density * scale, d.fontScale),
        content = content,
    )
}


/** Заставка: логотип и вспышка алого свечения «глаза демона». */
@Composable
private fun IntroSplash() {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "intro")
    val glow by t.animateFloat(0.3f, 1f, androidx.compose.animation.core.infiniteRepeatable(
        androidx.compose.animation.core.tween(600), androidx.compose.animation.core.RepeatMode.Reverse), label = "glow")
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Box(Modifier.size(220.dp).background(androidx.compose.ui.graphics.Brush.radialGradient(
            listOf(BDColors.Red.copy(alpha = 0.35f * glow), Color.Transparent))))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(online.blackdemon.app.R.drawable.bd_demon3d), null, Modifier.size(84.dp))
            Spacer(Modifier.height(14.dp))
            Row {
                Text("BLACK", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                Text("DEMON.", color = BDColors.Red, fontSize = 22.sp, fontWeight = FontWeight.Black)
            }
            Text("SHADOW NETWORK", color = BDColors.Red.copy(alpha = 0.8f), fontSize = 9.sp, letterSpacing = 3.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
