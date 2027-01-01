package online.layersync.blackdemon

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import online.layersync.blackdemon.data.Config
import online.layersync.blackdemon.data.Device
import online.layersync.blackdemon.data.Plan
import online.layersync.blackdemon.data.SubLink
import online.layersync.blackdemon.data.Store
import online.layersync.blackdemon.ui.BlackDemonApp
import online.layersync.blackdemon.ui.BlackDemonTheme
import online.layersync.blackdemon.vpn.BlackDemonVpnService
import online.layersync.blackdemon.vpn.Status
import online.layersync.blackdemon.vpn.VpnState

class MainActivity : ComponentActivity(), Actions {
    private val vm: MainViewModel by viewModels()
    private val openTab = MutableStateFlow("")

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) BlackDemonVpnService.start(this) else vm.say("Без разрешения VPN не включится")
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { connect() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        if (savedInstanceState == null) handle(intent)
        NewsWorker.schedule(this)
        lifecycleScope.launch { VpnState.error.collect { if (it.isNotBlank()) { vm.say(it); VpnState.error.value = "" } } }
        lifecycleScope.launch { for (url in vm.links) open(url) }
        setContent {
            val s by vm.state.collectAsStateWithLifecycle()
            val v by VpnState.info.collectAsStateWithLifecycle()
            val tab by openTab.collectAsStateWithLifecycle()
            BlackDemonTheme { BlackDemonApp(s, v, this, vm.messages, tab) { openTab.value = "" } }
        }
    }

    override fun onStart() { super.onStart(); vm.onStart() }
    override fun onStop() { vm.onStop(); super.onStop() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent?) {
        i?.data?.toString()?.let { vm.addKey(it, trusted = false) }
        i?.getStringExtra("tab")?.let { openTab.value = it }
    }

    override fun toggleVpn() {
        if (VpnState.info.value.status != Status.OFF) { BlackDemonVpnService.stop(this); return }
        val asked = Store(this).long("asked_notify") > 0
        if (Build.VERSION.SDK_INT >= 33 && !asked) { Store(this).long("asked_notify", 1); notifications.launch(Manifest.permission.POST_NOTIFICATIONS) } else connect()
    }

    private fun connect() {
        val p = runCatching { VpnService.prepare(this) }.getOrNull()
        if (p != null) vpnPermission.launch(p) else BlackDemonVpnService.start(this)
    }

    override fun open(url: String) {
        if (!url.startsWith("https://")) return
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) { vm.say("Нет приложения, чтобы открыть ссылку") }
    }

    /** Привязка Telegram: бот получает ключ этой подписки. Без ключа просто открывается бот. */
    override fun telegram() {
        val token = SubLink.token(Store(this).subUrl)
        open(if (token.length == 32 && vm.state.value.account?.telegram != true) "${Config.BOT}?start=$token" else Config.BOT)
    }

    override fun paste() {
        val t = getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (t.isBlank()) vm.say("В буфере обмена пусто") else vm.addKey(t, trusted = true)
    }

    override fun battery() { runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
    override fun vpnSettings() { runCatching { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) } }

    override fun addKey(text: String) = vm.addKey(text, trusted = true)
    override fun acceptKey(yes: Boolean) = vm.acceptKey(yes)
    override fun trial() = vm.trial()
    override fun refresh() { vm.refresh() }
    override fun pickCountry(title: String) = vm.pickCountry(title)
    override fun seenNews() = vm.seenNews()
    override fun seenNotices() = vm.seenNotices()
    override fun loadChat() { vm.loadChat() }
    override fun send(text: String, done: () -> Unit) = vm.send(text, done)
    override fun diagnostics() = vm.diagnostics()
    override fun buy(plan: Plan, fromBalance: Boolean, provider: String) = vm.buy(plan, fromBalance, provider)
    override fun topup(amount: Int, provider: String) = vm.topup(amount, provider)
    override fun promo(code: String, done: () -> Unit) = vm.promo(code, done)
    override fun autorenew(on: Boolean) = vm.autorenew(on)
    override fun removeDevice(d: Device) = vm.removeDevice(d)
    override fun checkUpdate() { vm.checkUpdate() }
    override fun downloadUpdate() = vm.downloadUpdate()
    override fun installUpdate() = vm.installUpdate()
    override fun ruDirect(on: Boolean) = vm.ruDirect(on)
    override fun appMode(mode: String) = vm.appMode(mode)
    override fun toggleApp(pkg: String) = vm.toggleApp(pkg)
    override fun loadApps() { vm.loadApps() }
    override fun logout() = vm.logout()
}
