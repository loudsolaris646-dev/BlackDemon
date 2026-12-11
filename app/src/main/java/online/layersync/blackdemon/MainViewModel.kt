package online.layersync.blackdemon

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import online.layersync.blackdemon.data.*
import online.layersync.blackdemon.vpn.Status
import online.layersync.blackdemon.vpn.VpnState

data class AppItem(val pkg: String, val label: String, val icon: ImageBitmap?)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    val servers = MutableStateFlow(store.links.mapNotNull { SubscriptionRepo.parseLink(it) })
    val selected = MutableStateFlow(store.selected)
    val manual = MutableStateFlow(store.manual)
    val provider = MutableStateFlow(store.provider)
    val userInfo = MutableStateFlow(store.userInfo)
    val account = MutableStateFlow(decodeAccount(store.account))
    val subUrl = MutableStateFlow(store.subUrl)
    val subAt = MutableStateFlow(store.subAt)
    val latency = MutableStateFlow<Int?>(null)
    /** Пинг каждого сервера по индексу (мс). Нет ключа — сервер не ответил. */
    val pings = MutableStateFlow<Map<Int, Int>>(emptyMap())
    val pinging = MutableStateFlow(false)
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow("")
    val bypass = MutableStateFlow(store.bypass)
    val apps = MutableStateFlow<List<AppItem>>(emptyList())
    val net = MutableStateFlow(store.net)
    val route = MutableStateFlow(store.route)
    val whitelist = MutableStateFlow(store.whitelist)

    init {
        manual.value = false
        store.manual = false
        viewModelScope.launch {
            while (true) {
                delay(6 * 60 * 60_000L)
                refreshNow(silent = true)
            }
        }
    }

    fun current(): Server? = servers.value.getOrNull(selected.value)

    /** При открытии приложения, если подписка старше получаса. */
    fun refreshIfStale() {
        if (subUrl.value.isBlank() || busy.value) return
        val at = subAt.value
        if (at != 0L && System.currentTimeMillis() - at < 2 * 60_000L) return
        refresh(silent = at != 0L && servers.value.isNotEmpty())
    }

    fun addSubscription(input: String) {
        val url = SubscriptionRepo.normalize(input)
        if (url == null) { message.value = "Подписка только с sub.layersync.online"; return }
        subUrl.value = url; store.subUrl = url
        refresh(reset = true)
    }

    fun refresh(reset: Boolean = false, silent: Boolean = false) = viewModelScope.launch {
        refreshNow(reset, silent)
    }

    private suspend fun refreshNow(reset: Boolean = false, silent: Boolean = false) {
        val url = subUrl.value.ifBlank { return }
        if (silent && busy.value) return
        if (!silent) { busy.value = true; message.value = "" }
        try {
            val r = SubscriptionRepo.fetch(url, hwid())
            val prev = servers.value.getOrNull(selected.value)?.link
            servers.value = r.servers; store.links = r.servers.map { it.link }
            provider.value = r.title; store.provider = r.title
            userInfo.value = r.userInfo; store.userInfo = r.userInfo
            account.value = r.account; store.account = r.account.encode()
            val now = System.currentTimeMillis()
            subAt.value = now; store.subAt = now
            if (reset) { manual.value = false; store.manual = false }
            val same = prev?.let { link -> r.servers.indexOfFirst { it.link == link } } ?: -1
            if (manual.value && same >= 0) select(same)
            else if (selected.value !in r.servers.indices) select(0)
            if (!silent) message.value = ""
            measure()
        } catch (e: Exception) {
            if (!silent || servers.value.isEmpty()) message.value = "Ошибка: ${e.message}"
        } finally {
            if (!silent) busy.value = false
        }
    }

    /** Перед подключением: в авторежиме берёт самый быстрый живой транспорт. */
    suspend fun prepareConnect() {
        if (subUrl.value.isNotBlank() && System.currentTimeMillis() - subAt.value > 6 * 60 * 60_000L) {
            refreshNow(silent = true)
        }
        if (!manual.value) measure()
    }

    /** Ручной выбор круга. */
    fun select(i: Int, byUser: Boolean = false) {
        selected.value = i; store.selected = i
        if (byUser) { manual.value = true; store.manual = true }
        latency.value = pings.value[i]
    }

    /** Вернуть автовыбор: самый быстрый живой транспорт. */
    fun autoPick() { manual.value = false; store.manual = false; pingAll() }

    fun pingAll() = viewModelScope.launch { measure() }

    private suspend fun measure() {
        val list = servers.value
        if (list.isEmpty()) return
        pinging.value = true
        try {
            val res = coroutineScope {
                list.mapIndexed { i, s -> async { i to SubscriptionRepo.tcpPing(s.host, s.port) } }.awaitAll()
                    .filter { it.second >= 0 }.toMap()
            }
            pings.value = res
            if (!manual.value && VpnState.status.value == Status.OFF) {
                res.minByOrNull { it.value }?.let { selected.value = it.key; store.selected = it.key }
            }
            latency.value = res[selected.value]
        } finally {
            pinging.value = false
        }
    }

    fun loadApps() = viewModelScope.launch {
        if (apps.value.isNotEmpty()) return@launch
        val ctx = getApplication<Application>()
        apps.value = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != ctx.packageName }
                .map { ai ->
                    AppItem(ai.packageName, pm.getApplicationLabel(ai).toString(),
                        runCatching { pm.getApplicationIcon(ai).toBitmap(96, 96).asImageBitmap() }.getOrNull())
                }
                .sortedWith(compareByDescending<AppItem> { it.pkg in bypass.value }.thenBy { it.label.lowercase() })
        }
    }

    fun toggleBypass(pkg: String) {
        val s = bypass.value.toMutableSet()
        if (!s.add(pkg)) s.remove(pkg)
        bypass.value = s; store.bypass = s
    }

    fun setNet(v: String) { net.value = v; store.net = v }
    fun setRoute(v: String) { route.value = v; store.route = v }

    fun toggleWhitelist(pkg: String) {
        val s = whitelist.value.toMutableSet()
        if (!s.add(pkg)) s.remove(pkg)
        whitelist.value = s; store.whitelist = s
    }

    fun clear() {
        store.clear(); servers.value = emptyList(); provider.value = ""; userInfo.value = ""
        account.value = Account(); subUrl.value = ""; subAt.value = 0L; latency.value = null; pings.value = emptyMap()
        manual.value = false; message.value = "Подписка удалена"
    }

    private fun hwid(): String {
        val id = Settings.Secure.getString(getApplication<Application>().contentResolver, Settings.Secure.ANDROID_ID) ?: "blackdemon"
        val clean = id.filter { it.isLetterOrDigit() }
        return ("BD$clean").take(32).padEnd(12, 'X')
    }
}
