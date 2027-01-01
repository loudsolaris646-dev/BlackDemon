package online.layersync.blackdemon

import android.app.Application
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import online.layersync.blackdemon.data.*
import online.layersync.blackdemon.vpn.BlackDemonVpnService
import online.layersync.blackdemon.vpn.Status
import online.layersync.blackdemon.vpn.VpnState
import org.json.JSONObject
import java.util.UUID

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val api = Api({ store.token }, store.deviceId)
    private val updater = Updater(app)
    val state = MutableStateFlow(fromCache())
    val messages = Channel<String>(Channel.BUFFERED)
    val links = Channel<String>(Channel.BUFFERED)
    private var live: Job? = null
    private var refreshedAt = 0L

    /** Сначала показываем сохранённое: приложение полезно и без сети. */
    private fun fromCache() = AppState(
        hasKey = store.subUrl.isNotBlank(), account = Parse.account(store.cached("account")), plans = Parse.plans(store.cached("plans")),
        news = Parse.news(store.cached("news")), notices = Parse.notices(store.cached("notices")).reversed(), config = Parse.config(store.cached("config")),
        release = Parse.release(store.cached("release")), countries = countries(Parse.servers(store.cached("servers"))), place = store.place,
        newsSeen = store.long("news_seen"), noticeSeen = store.long("notice_seen"), ruDirect = store.ruDirect, appMode = store.appMode,
        bypass = store.bypass, only = store.only,
    )

    private fun countries(states: List<ServerState>): List<Country> {
        val own = store.links.mapNotNull { Servers.one(it) }.map { placeOf(it.name) }
        val all = LinkedHashMap<String, Country>()
        own.forEach { all[it.title] = Country(it.title, it.code, false) }
        states.groupBy { placeOf(it.name) }.forEach { (p, s) -> all[p.title] = Country(p.title, p.code, s.none { it.status == "ok" }) }
        return all.values.toList()
    }

    // ---------- обновление данных ----------
    fun onStart() {
        if (System.currentTimeMillis() - refreshedAt > 30_000) refresh(quiet = true)
        live?.cancel()
        live = viewModelScope.launch { while (true) { if (store.token.isBlank()) delay(5_000) else waitNotices() } }
    }
    fun onStop() { live?.cancel(); live = null }

    private suspend fun waitNotices() {
        try {
            val after = state.value.notices.maxOfOrNull { it.id } ?: 0L
            val fresh = Parse.notices(api.get("/api/v1/notices/wait?after=$after&timeout=12"))
            if (fresh.isNotEmpty()) { addNotices(fresh); account(); if (state.value.chat != null) loadChatNow() }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { delay(20_000) }
    }

    private fun addNotices(fresh: List<Notice>) {
        state.update { s -> s.copy(notices = (fresh + s.notices).distinctBy { it.id }.sortedByDescending { it.id }.take(100)) }
        store.long("notice_pushed", maxOf(store.long("notice_pushed"), state.value.notices.maxOfOrNull { it.id } ?: 0))
    }

    fun refresh(quiet: Boolean = false) = viewModelScope.launch {
        refreshedAt = System.currentTimeMillis()
        if (!quiet) state.update { it.copy(loading = true) }
        val jobs = mutableListOf(
            launch { load("news", "/api/v1/news") { b -> state.update { it.copy(news = Parse.news(b)) } } },
            launch { load("config", "/api/v1/config") { b -> state.update { it.copy(config = Parse.config(b)) } } },
            launch { release() },
        )
        if (store.token.isNotBlank()) jobs += listOf(
            launch { account() }, launch { subscription() },
            launch { load("plans", "/api/v1/plans") { b -> state.update { it.copy(plans = Parse.plans(b)) } } },
            launch { load("servers", "/api/v1/servers") { b -> state.update { it.copy(countries = countries(Parse.servers(b))) } } },
            launch { load("", "/api/v1/usage?days=14") { b -> state.update { it.copy(usage = Parse.usage(b)) } } },
            launch { load("", "/api/v1/history?limit=20") { b -> state.update { it.copy(history = Parse.history(b)) } } },
            launch { load("notices", "/api/v1/notices?after=0") { b -> addNotices(Parse.notices(b)) } },
        )
        jobs.joinAll()
        state.update { it.copy(loading = false) }
    }

    private suspend fun load(key: String, path: String, use: (String) -> Unit): Boolean = try {
        val b = api.get(path); use(b); if (key.isNotBlank()) store.cache(key, b); true
    } catch (e: CancellationException) { throw e } catch (e: Exception) { false }

    private suspend fun account() {
        try {
            val b = api.get("/api/v1/account"); store.cache("account", b)
            state.update { it.copy(account = Parse.account(b), offline = false) }
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            state.update { it.copy(offline = e !is ApiError) }
            if (e is ApiError && e.code == 404) messages.send("Ключ больше не действует. Получите новый в Telegram")
        }
    }

    private suspend fun subscription(): Boolean = try {
        val s = api.subscription(store.subUrl)
        store.links = s.servers.map { it.link }; store.userInfo = s.userInfo; store.linksAt = System.currentTimeMillis()
        state.update { it.copy(countries = countries(Parse.servers(store.cached("servers")))) }
        true
    } catch (e: CancellationException) { throw e } catch (e: Exception) {
        if (e is ApiError || store.links.isEmpty()) messages.send(e.human()); false
    }

    private suspend fun release() = try {
        val b = api.manifest(); store.cache("release", b); state.update { it.copy(release = Parse.release(b)) }; true
    } catch (e: CancellationException) { throw e } catch (e: Exception) { false }

    // ---------- ключ ----------
    fun addKey(text: String, trusted: Boolean) {
        val url = SubLink.normalize(text) ?: run { say("Не похоже на ключ BlackDemon"); return }
        if (url == store.subUrl) { refresh(); return }
        if (!trusted && store.subUrl.isNotBlank()) { state.update { it.copy(pendingKey = url) }; return }
        useKey(url)
    }

    fun acceptKey(yes: Boolean) {
        val url = state.value.pendingKey
        state.update { it.copy(pendingKey = "") }
        if (yes && url.isNotBlank()) useKey(url)
    }

    private fun useKey(url: String) {
        BlackDemonVpnService.stop(getApplication())
        store.clearAccount(); store.subUrl = url
        state.value = fromCache()
        refresh()
    }

    fun trial() = act {
        val dev = Settings.Secure.getString(getApplication<Application>().contentResolver, Settings.Secure.ANDROID_ID) ?: store.deviceId
        val r = api.post("/api/v1/trial", JSONObject().put("device", dev))
        if (r.optBoolean("ok")) addKey(r.optString("subscription_url"), trusted = true)
        else messages.send(r.optString("message").ifBlank { "Пробный период недоступен" })
    }

    fun logout() {
        BlackDemonVpnService.stop(getApplication())
        store.clearAccount(); state.value = fromCache(); refresh(quiet = true)
    }

    // ---------- кабинет ----------
    fun buy(plan: Plan, fromBalance: Boolean, provider: String) = act {
        val r = if (fromBalance) api.post("/api/v1/purchase", JSONObject().put("plan_id", plan.id), UUID.randomUUID().toString())
                else api.post("/api/v1/checkout", JSONObject().put("plan_id", plan.id).put("provider", provider))
        when {
            r.optBoolean("ok") && fromBalance -> { messages.send("Подписка продлена"); refresh(quiet = true) }
            r.optBoolean("ok") -> links.send(r.optString("url"))
            else -> messages.send(payError(r))
        }
    }

    fun topup(amount: Int, provider: String) = act {
        val r = api.post("/api/v1/topup", JSONObject().put("amount", amount).put("provider", provider))
        if (r.optBoolean("ok")) links.send(r.optString("url")) else messages.send(payError(r))
    }

    private fun payError(r: JSONObject) = when (r.optString("error")) {
        "link_telegram" -> "Для оплаты привяжите Telegram в профиле"
        "no_providers", "no providers" -> "Оплата временно недоступна"
        "insufficient" -> "На балансе не хватает ${rub(r.optInt("need"))}"
        else -> "Не удалось создать платёж. Попробуйте позже"
    }

    fun promo(code: String, done: () -> Unit) = act {
        val r = api.post("/api/v1/promo", JSONObject().put("code", code.trim()))
        messages.send(r.optString("message").ifBlank { "Не удалось применить промокод" })
        if (r.optBoolean("ok")) { done(); refresh(quiet = true) }
    }

    fun autorenew(on: Boolean) = act {
        try { api.post("/api/v1/autorenew", JSONObject().put("enabled", on)); account() } catch (e: ApiError) {
            messages.send(if (e.code == 409) "Автопродление станет доступно после первой покупки" else e.human())
        }
    }

    fun removeDevice(d: Device) = act {
        api.post("/api/v1/devices/delete", JSONObject().put("hwid", d.hwid)); account(); subscription()
    }

    // ---------- поддержка ----------
    fun loadChat() = viewModelScope.launch { loadChatNow() }
    private suspend fun loadChatNow() { if (store.token.isNotBlank()) load("", "/api/v1/support/thread") { b -> state.update { it.copy(chat = Parse.chat(b)) } } }

    fun send(text: String, done: () -> Unit) {
        if (text.isBlank() || state.value.sending) return
        viewModelScope.launch {
            state.update { it.copy(sending = true) }
            try { api.post("/api/v1/support/send", JSONObject().put("text", text.trim().take(2000))); done(); loadChatNow() }
            catch (e: CancellationException) { throw e } catch (e: Exception) { messages.send(e.human()) }
            finally { state.update { it.copy(sending = false) } }
        }
    }

    /** Без ключей и адресов: только то, что помогает понять причину обрыва. */
    fun diagnostics() = act {
        val cm = getApplication<Application>().getSystemService(android.telephony.TelephonyManager::class.java)
        val v = VpnState.info.value
        api.post("/api/v1/diag", JSONObject().put("text", listOf(
            "Версия: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", "Телефон: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
            "Оператор: ${cm?.networkOperatorName.orEmpty()} ${cm?.networkOperator.orEmpty()}", "Состояние: ${v.status}, ${v.place}, ${v.pingMs} мс",
            "Серверов: ${store.links.size}, обновлены ${timeOf(store.linksAt / 1000)}", "Ошибка: ${VpnState.error.value.ifBlank { "нет" }}").joinToString("\n")))
        messages.send("Отчёт отправлен в поддержку"); loadChatNow()
    }

    fun seenNews() { val id = state.value.news.maxOfOrNull { it.id } ?: return; store.long("news_seen", id); state.update { it.copy(newsSeen = id) } }
    fun seenNotices() { val id = state.value.notices.maxOfOrNull { it.id } ?: return; store.long("notice_seen", id); state.update { it.copy(noticeSeen = id) } }

    // ---------- обновление приложения ----------
    fun checkUpdate() = viewModelScope.launch {
        state.update { it.copy(checking = true) }
        val ok = release()
        state.update { it.copy(checking = false) }
        messages.send(if (!ok) "Не удалось проверить обновления" else if (state.value.update == null) "Установлена последняя версия" else "Доступна версия ${state.value.update?.name}")
    }

    fun downloadUpdate() {
        val r = state.value.update ?: return
        if (state.value.download is Download.Running) return
        state.update { it.copy(download = Download.Running(0f)) }
        viewModelScope.launch {
            val res = try {
                Download.Ready(updater.download(r) { p -> if (p - ((state.value.download as? Download.Running)?.progress ?: 0f) > 0.01f) state.update { it.copy(download = Download.Running(p)) } })
            } catch (e: CancellationException) { throw e } catch (e: SecurityException) { Download.Failed(e.message ?: "Проверка не пройдена") }
            catch (e: Exception) { Download.Failed("Загрузка прервалась. Повторите, она продолжится с того же места") }
            state.update { it.copy(download = res) }
            if (res is Download.Ready) installUpdate()
        }
    }

    fun installUpdate() {
        val d = state.value.download as? Download.Ready ?: return
        runCatching { updater.install(d.file) }.onFailure { say("Не удалось открыть установщик") }
    }

    // ---------- настройки ----------
    private fun applyToVpn() { if (VpnState.info.value.status != Status.OFF) BlackDemonVpnService.start(getApplication()) }
    fun pickCountry(t: String) { if (t == store.place) return; store.place = t; state.update { it.copy(place = t) }; applyToVpn() }
    fun ruDirect(on: Boolean) { store.ruDirect = on; state.update { it.copy(ruDirect = on) }; applyToVpn() }
    fun appMode(m: String) { store.appMode = m; state.update { it.copy(appMode = m) }; if (m != "only" || store.only.isNotEmpty()) applyToVpn() }
    private var applyLater: Job? = null
    fun toggleApp(pkg: String) {
        fun Set<String>.flip() = if (pkg in this) this - pkg else this + pkg
        if (state.value.appMode == "only") { store.only = store.only.flip() } else { store.bypass = store.bypass.flip() }
        state.update { it.copy(only = store.only, bypass = store.bypass) }
        applyLater?.cancel(); applyLater = viewModelScope.launch { delay(2_000); if (store.appMode != "only" || store.only.isNotEmpty()) applyToVpn() }
    }

    fun loadApps() = viewModelScope.launch {
        if (state.value.apps.isNotEmpty()) return@launch
        val ctx = getApplication<Application>()
        val list = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.applicationInfo }.distinctBy { it.packageName }.filter { it.packageName != ctx.packageName }
                .map { AppItem(it.packageName, pm.getApplicationLabel(it).toString(), runCatching { pm.getApplicationIcon(it).toBitmap(96, 96).asImageBitmap() }.getOrNull()) }
                .sortedWith(compareByDescending<AppItem> { it.pkg in store.bypass || it.pkg in store.only }.thenBy { it.label.lowercase() })
        }
        state.update { it.copy(apps = list) }
    }

    fun say(text: String) { messages.trySend(text) }

    private fun act(block: suspend () -> Unit) {
        if (state.value.busy) return
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { messages.send(e.human()) }
            finally { state.update { it.copy(busy = false) } }
        }
    }
}
