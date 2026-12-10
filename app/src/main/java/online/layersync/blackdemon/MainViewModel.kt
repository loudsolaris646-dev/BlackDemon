package online.layersync.blackdemon

import android.app.Application
import android.content.Intent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
    val subUrl = MutableStateFlow(store.subUrl)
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

    init { if (subUrl.value.isNotBlank()) refresh() else pingAll() }

    fun current(): Server? = servers.value.getOrNull(selected.value)

    fun addSubscription(input: String) {
        val url = SubscriptionRepo.normalize(input)
        if (url == null) { message.value = "Неверная ссылка или токен"; return }
        subUrl.value = url; store.subUrl = url
        refresh(reset = true)
    }

    fun refresh(reset: Boolean = false) = viewModelScope.launch {
        val url = subUrl.value.ifBlank { return@launch }
        busy.value = true; message.value = ""
        try {
            val r = SubscriptionRepo.fetch(url)
            servers.value = r.servers; store.links = r.servers.map { it.link }
            provider.value = r.title; store.provider = r.title
            userInfo.value = r.userInfo; store.userInfo = r.userInfo
            if (reset) { manual.value = false; store.manual = false }
            if (reset || selected.value >= r.servers.size) select(0)
            message.value = ""
            pingAll()
        } catch (e: Exception) { message.value = "Ошибка: ${e.message}" }
        busy.value = false
    }

    /** Ручной выбор круга. */
    fun select(i: Int, byUser: Boolean = false) {
        selected.value = i; store.selected = i
        if (byUser) { manual.value = true; store.manual = true }
        latency.value = pings.value[i]
    }

    /** Вернуть автовыбор: самый быстрый круг по пингу. */
    fun autoPick() { manual.value = false; store.manual = false; pingAll() }

    /** Пингует все серверы параллельно; без ручного выбора переключается на самый быстрый. */
    fun pingAll() = viewModelScope.launch {
        val list = servers.value
        if (list.isEmpty()) return@launch
        pinging.value = true
        val res = list.mapIndexed { i, s -> async { i to SubscriptionRepo.tcpPing(s.host, s.port) } }.awaitAll()
            .filter { it.second >= 0 }.toMap()
        pings.value = res
        if (!manual.value && VpnState.status.value == Status.OFF) {
            res.minByOrNull { it.value }?.let { selected.value = it.key; store.selected = it.key }
        }
        latency.value = res[selected.value]
        pinging.value = false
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
        subUrl.value = ""; latency.value = null; pings.value = emptyMap()
        manual.value = false; message.value = "Подписка удалена"
    }
}
