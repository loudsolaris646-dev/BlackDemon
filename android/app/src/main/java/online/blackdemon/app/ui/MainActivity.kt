package online.blackdemon.app.ui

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
import online.blackdemon.app.AppViewModel

enum class Screen { HOME, PLANS, ACCOUNT, NOTICES, SETTINGS, ROUTING, APPS }

/** Куда ведёт «Назад» с каждого экрана. */
private fun Screen.parent() = when (this) {
    Screen.APPS -> Screen.ROUTING
    Screen.ROUTING -> Screen.SETTINGS
    else -> Screen.HOME
}

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    private val vpnLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.onVpnPermission(it.resultCode == RESULT_OK)
    }
    private val notifLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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

    /** blackdemon://import/<id> и https://app.blackdemon.online/import/<id> */
    private fun handleIntent(i: Intent?) {
        val uri = i?.data ?: return
        vm.importFromLink(uri.toString())
        i.data = null
    }
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val s by vm.ui.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.toast.collect { snack.showSnackbar(it) } }
    BackHandler(enabled = screen != Screen.HOME) {
        if (screen == Screen.NOTICES) vm.markNoticesRead()
        screen = screen.parent()
    }
    val isTab = NAV_TABS.any { it.screen == screen }
    GlassBackground {
        Scaffold(snackbarHost = { SnackbarHost(snack) }, containerColor = Color.Transparent) { pad ->
            Box(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
                when {
                    !s.ready -> Unit
                    !s.hasKey -> Box(Modifier.padding(bottom = pad.calculateBottomPadding())) { OnboardingScreen(s, vm) }
                    else -> {
                        Box(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding() + if (isTab) 80.dp else 0.dp)) {
                            AnimatedContent(screen, label = "screen") { sc ->
                                when (sc) {
                                    Screen.HOME -> HomeScreen(s, vm, open = { screen = it })
                                    Screen.PLANS -> PlansScreen(s, vm)
                                    Screen.ACCOUNT -> AccountScreen(s, vm, openPlans = { screen = Screen.PLANS })
                                    Screen.NOTICES -> NotificationsScreen(s, vm, back = { vm.markNoticesRead(); screen = Screen.HOME })
                                    Screen.SETTINGS -> SettingsScreen(s, vm, open = { screen = it }, back = null)
                                    Screen.ROUTING -> RoutingScreen(s, vm, open = { screen = it }, back = { screen = Screen.SETTINGS })
                                    Screen.APPS -> AppsScreen(s, vm, back = { screen = Screen.ROUTING })
                                }
                            }
                        }
                        if (isTab) GlassNavBar(screen, { screen = it }, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
    }
}
