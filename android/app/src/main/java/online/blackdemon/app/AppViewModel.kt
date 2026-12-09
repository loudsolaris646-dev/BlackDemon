package online.blackdemon.app

import android.app.Application
import android.content.Intent
import android.net.VpnService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import online.blackdemon.app.data.Optimizer
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import online.blackdemon.app.core.ConfigBuilder
import online.blackdemon.app.core.SubLink
import online.blackdemon.app.core.groupTitle
import online.blackdemon.app.data.Account
import online.blackdemon.app.data.AppUpdate
import online.blackdemon.app.data.CountryStat
import online.blackdemon.app.data.DeviceInfo
import online.blackdemon.app.data.KeyRevokedException
import online.blackdemon.app.data.Latency
import online.blackdemon.app.data.NetKind
import online.blackdemon.app.core.RouteMode
import online.blackdemon.app.core.Routing
import online.blackdemon.app.data.NetworkMonitor
import online.blackdemon.app.data.Notice
import online.blackdemon.app.data.Notices
import online.blackdemon.app.data.PanelApi
import online.blackdemon.app.data.Prefs
import online.blackdemon.app.data.SubInfo
import online.blackdemon.app.data.Subscription
import online.blackdemon.app.data.SubscriptionException
import online.blackdemon.app.data.Updater
import online.blackdemon.app.vpn.XrayVpnService
import online.blackdemon.app.vpn.VpnStatusBus

/** Всё, что видит интерфейс. Адреса серверов, протоколы и ключ — не сюда. */
/** MTU туннеля: пакеты внутри TUN несёт TCP-соединение Xray, поэтому крупный MTU безопасен и быстрее. */
private const val TUN_MTU = 8500

data class UiState(
    val ready: Boolean = false,
    val hasKey: Boolean = false,
    val maskedKey: String = "",
    val subUrl: String = "",
    val status: String = "stopped",      // stopped | connecting | connected
    val error: String? = null,
    val busy: Boolean = false,
    val groups: List<String> = emptyList(),
    val selected: String = "",
    val pinned: Boolean = false,
    val best: String? = null,
    val pings: Map<String, Int?> = emptyMap(),
    val nodeStats: Map<String, CountryStat> = emptyMap(),
    val account: Account? = null,
    val subInfo: SubInfo = SubInfo(),
    val subUpdatedAt: Long = 0,
    val notices: List<Notice> = emptyList(),
    val unread: Int = 0,
    val update: AppUpdate? = null,
    val updateProgress: Float? = null,
    val connectedAt: Long? = null,
    val whitelistMode: Boolean = false,
    val autoConnect: Boolean = false,
    val mobileBoost: Boolean = true,
    val netKind: NetKind = NetKind.OTHER,
    val netProfile: online.blackdemon.app.data.NetProfile = online.blackdemon.app.data.NetProfile.WIFI,
    val myHwid: String = "",
    val routing: Routing = Routing(),
    val updateChecking: Boolean = false,
    val latestVersion: String? = null,
    val plans: List<online.blackdemon.app.data.Plan> = emptyList(),
    val speedDown: Long = 0,                 // байт/с
    val speedUp: Long = 0,
    val downHistory: List<Long> = emptyList(),
    val upHistory: List<Long> = emptyList(),
    val notifyStatus: Boolean = true,
    val popups: Boolean = true,
    val buying: String? = null,             // код ранга, который сейчас покупается с баланса
    val wlForce: Boolean = false,           // «White list» включён вручную: всегда через мост белых списков
    val hasWl: Boolean = false,             // в подписке есть мост белых списков
    val wlLink: String = "",                // своя ссылка моста White list
    val activity: String = "",
    val wlAvailable: Boolean = false,       // мост отвечает — White list можно включить
    val wlRoute: String = "all",
    val history: List<online.blackdemon.app.data.Session> = emptyList(),
    val sessionDown: Long = 0,
    val sessionUp: Long = 0,            // трафик через мост: all | blocked              // что сейчас делает приложение (строка вверху главного экрана)
) {
    val connected get() = status == "connected"
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val prefs = Prefs(ctx)
    private val sub = Subscription(ctx, prefs)
    private val notices = Notices(prefs)
    private val net = NetworkMonitor(ctx)

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui

    /** Запрос системного разрешения VPN — выполняет Activity. */
    private val _vpnPermission = MutableSharedFlow<Intent>(extraBufferCapacity = 1)
    val vpnPermission: SharedFlow<Intent> = _vpnPermission

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toast: SharedFlow<String> = _toast
    fun showToast(text: String) { _toast.tryEmit(text) }

    /** Новое уведомление, пока приложение открыто: показываем всплывающим окном поверх экрана. */
    private val _popup = MutableSharedFlow<online.blackdemon.app.data.Notice>(extraBufferCapacity = 8)
    val popup: SharedFlow<online.blackdemon.app.data.Notice> = _popup

    /** Открыть экран по нажатию на системное уведомление. */
    val openRequest = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 2)

    // ── состояние ────────────────────────────────────────────
    private var status = XrayVpnService.realStatus()
    private var error: String? = null
    private var busy = false
    private var selected = prefs.str("selected") ?: ""
    private var pinned = prefs.bool("pinned", false)
    private var pings: Map<String, Int?> = emptyMap()
    private var nodeStats: Map<String, CountryStat> = emptyMap()
    private var account: Account? = prefs.str("account")?.let { runCatching { PanelApi.parseAccount(it) }.getOrNull() }
    private var update: AppUpdate? = null
    private var updateChecking = false
    private var latestVersion: String? = null
    private var plans: List<online.blackdemon.app.data.Plan> = emptyList()
    private val downHist = ArrayDeque<Long>()
    private val upHist = ArrayDeque<Long>()
    private var lastRx = -1L
    private var lastTx = -1L
    private var updateProgress: Float? = null
    private var connectedAt: Long? = null
    private var whitelistMode = false
    private var wlForce = prefs.bool("wl_force", false)
    private var wlRoute = prefs.str("wl_route") ?: "all"   // all | blocked
    private var activity = ""
    private var buying: String? = null
    // история подключений и статистика сессии (объявлены до init: publish() читает их при старте)
    private var sessRx = -1L
    private var sessTx = -1L
    private var sessCountry = ""
    private var history: List<online.blackdemon.app.data.Session> = online.blackdemon.app.data.Session.load(prefs)
    private fun act(text: String) { if (text != activity) { activity = text; publish() } }
    private fun pingOf(g: String) = pings[g]?.let { " · $it мс" } ?: ""
    /** Состояние в покое: защищено / готово. */
    private fun idleActivity() = when {
        connected -> "Защищено · ${groupTitle(selected)}${pingOf(selected)} · ${net.profile.value.label}" + if (whitelistMode) " · мост" else ""
        selected.isNotEmpty() -> "Готово · лучший: ${groupTitle(selected)}${pingOf(selected)}"
        else -> "Готово к подключению"
    }
    // Автоподключение при запуске выключено по умолчанию (один раз сбрасываем и у тех, у кого было включено)
    private var autoConnect = run {
        if (!prefs.bool("auto_connect_v2", false)) { prefs.putBool("auto_connect", false); prefs.putBool("auto_connect_v2", true) }
        prefs.bool("auto_connect", false)
    }
    private var mobileBoost = prefs.bool("mobile_boost", true)
    private var notifyStatus = prefs.bool("notify_status", true)
    private var popups = prefs.bool("notice_popups", true)
    private var routing = Routing(
        mode = RouteMode.of(prefs.str("route_mode")),
        directDomains = prefs.str("route_direct").orEmpty().split('\n').filter { it.isNotBlank() },
        proxyDomains = prefs.str("route_proxy").orEmpty().split('\n').filter { it.isNotBlank() },
        bypassApps = prefs.str("route_apps").orEmpty().split(',').filter { it.isNotBlank() }.toSet(),
    )
    private var uv = prefs.int("sync_uv")
    private var gv = prefs.int("sync_gv")
    private var deadStrikes = 0
    private var betterStrikes = 0
    private val measureLock = Mutex()
    private val syncLock = Mutex()
    private var connectAfterPermission = false
    private val hwid = DeviceInfo.hwid(ctx)

    private val statusText = mapOf(
        "DISABLED" to "Подписка отключена. Напишите в поддержку через бота.",
        "LIMITED" to "Доступ ограничен. Напишите в поддержку через бота.",
        "EXPIRED" to "Подписка закончилась. Продлите её в боте — всё заработает сразу.",
    )

    private val connected get() = status == "connected"
    private val foreground get() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    /** Экран виден. Пока приложение свёрнуто, циклы экрана спят и не будят процессор (экономия батареи). */
    private val fg = ProcessLifecycleOwner.get().lifecycle.currentStateFlow
    private val groups get() = builder().groupTags()

    private val mobileMode get() = mobileBoost && net.isMobile
    /** Параметры соединения под текущую сеть; «Оптимизация под сеть» выключена → базовые. */
    private val netTune get() = if (mobileBoost) net.profile.value.tune else online.blackdemon.app.data.NetProfile.WIFI.tune
    @Volatile private var geoReady = false
    private val optimizer = Optimizer(ctx, prefs)
    private var probing = false
    /** В режиме моста White list — свой выбор трафика (весь / только заблокированное). */
    private fun effectiveRouting() =
        if (selected == "wl" && wlRoute == "blocked") routing.copy(mode = online.blackdemon.app.core.RouteMode.BLOCKED_ONLY) else routing

    private fun builder() = ConfigBuilder(sub.nodes, selected, mobileMode, effectiveRouting(), geoReady, optimizer.rank, optimizer.resolved, netTune)

    /** Автовыбор транспорта: проверка всех серверов/транспортов в фоне (раз в 10 мин и при смене сети). */
    private fun probeTransports(force: Boolean = false) {
        if (probing || sub.nodes.isEmpty()) return
        probing = true
        viewModelScope.launch {
            try {
                if (!connected) act("Подбираем лучший протокол…")
                optimizer.probe(sub.nodes, mobileMode, net.kind.value.name, force, netTune)
                if (status != "connecting") act(idleActivity())
                checkTransportChange()
            } finally { probing = false }
        }
    }

    private fun publish() {
        _ui.value = UiState(
            ready = true, hasKey = sub.link != null, maskedKey = sub.link?.masked ?: "", subUrl = sub.link?.url ?: "",
            status = status, error = error, busy = busy, groups = groups, selected = selected, pinned = pinned,
            best = bestGroup(), pings = pings, nodeStats = nodeStats, account = account, subInfo = sub.info,
            subUpdatedAt = sub.updatedAt, notices = notices.items, unread = notices.unread, update = update,
            updateProgress = updateProgress, connectedAt = connectedAt, whitelistMode = whitelistMode,
            autoConnect = autoConnect, mobileBoost = mobileBoost, netKind = net.kind.value, netProfile = net.profile.value, myHwid = hwid,
            routing = routing, updateChecking = updateChecking, latestVersion = latestVersion,
            plans = plans.ifEmpty { account?.plans.orEmpty() },
            speedDown = downHist.lastOrNull() ?: 0, speedUp = upHist.lastOrNull() ?: 0,
            downHistory = downHist.toList(), upHistory = upHist.toList(), notifyStatus = notifyStatus, popups = popups,
            buying = buying,
            wlForce = wlForce,
            hasWl = sub.nodes.any { it.isWl },
            wlLink = sub.wlLink,
            activity = activity,
            wlAvailable = sub.nodes.any { it.isWl } && pings["wl"] != null,
            wlRoute = wlRoute,
            history = history,
            sessionDown = sessionBytes().first,
            sessionUp = sessionBytes().second,
        )
    }

    init {
        // российские приложения — мимо VPN по умолчанию: банки, Госуслуги, маркетплейсы проверяют VPN и
        // блокируют вход. Исключённое приложение ходит через обычную сеть и VPN не видит.
        // Один раз, только установленные; дальше — выбор пользователя в «Без VPN».
        syncRuApps()
        publish()
        XrayVpnService.setBypassApps(ctx, routing.bypassApps)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { geoReady = XrayVpnService.ensureGeo(ctx) }
        viewModelScope.launch { VpnStatusBus.status.collect { onStatus(it) } }
        viewModelScope.launch {
            VpnStatusBus.errors.collect {
                error = it; publish()
                Notifier.status(ctx, "fail", "Сбой подключения", it, minGapMs = 60_000)
            }
        }
        viewModelScope.launch { net.kind.drop(1).collect { onNetChange() } }
        viewModelScope.launch { net.profile.drop(1).collect { onProfileChange(it) } }
        viewModelScope.launch { startup() }
        // живой пинг — каждые 6 с
        // страховка: экран сверяется с фактическим состоянием туннеля каждые 1,5 с
        fgLoop(1_500) {
            val real = XrayVpnService.realStatus()
            if (status != real && connectJob?.isActive != true) onStatus(real)
        }
        // Всё ниже — только пока экран открыт. В фоне приложение не будит радио и процессор:
        // здоровье туннеля проверяет само ядро, подписку и уведомления — SubWorker, обновления — UpdateWorker.
        // пинги серверов — каждые 8 с
        fgLoop(8_000) { measureNow() }
        // ноды из панели — каждые 45 с
        fgLoop(45_000) { nodesNow() }
        // версии панели — каждые 60 с
        fgLoop(60_000) { syncNow() }
        // уведомления (бот /notice) — онлайн, пока приложение открыто
        fgLoop(20_000) { if (sub.link != null) pullNotices() }
        // подписка — каждые 10 мин
        fgLoop(600_000) { periodic() }
        // скорость: трафик ядра Xray (само приложение вне VPN, его сокеты = весь трафик туннеля)
        viewModelScope.launch {
            while (true) {
                delay(1_000)
                if (connected && foreground) sampleSpeed() else {
                    if (lastRx >= 0) { lastRx = -1; lastTx = -1; downHist.clear(); upHist.clear(); publish() }
                    // свёрнуто или нет VPN — не тикаем каждую секунду, ждём экран и подключения
                    awaitForeground()
                    if (!connected) delay(2_000)
                }
            }
        }
        // обновления приложения — каждые 10 минут
        fgLoop(600_000) { checkUpdates(manual = false) }
        fgLoop(600_000) { probeTransports() }
        // Сторож связи в фоне: пока VPN включён, а приложение свёрнуто (вы в браузере), раз в 30 с
        // один лёгкий запрос через туннель. Трафик перестал идти — сами переключаемся на рабочий сервер.
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                if (connected && !foreground && !healing) onHealth(tunnelAlive())
                // новости и объявления в режиме онлайн и в фоне: раз в минуту, пока VPN включён
                if (connected && !foreground && sub.link != null && (++bgTick % 2 == 0)) runCatching { pullNotices() }
            }
        }
    }

    /**
     * Банки, Госуслуги, маркетплейсы проверяют VPN и блокируют вход. Каждое такое приложение,
     * установленное позже, тоже сразу идёт мимо VPN. Выбор пользователя («через VPN») не трогаем:
     * приложение добавляется только один раз — при первом появлении.
     */
    private fun syncRuApps() {
        val seen = prefs.str("ru_apps_seen")?.split(',')?.filter { it.isNotEmpty() }?.toSet()
            ?: if (prefs.bool("ru_apps_applied", false)) routing.bypassApps else emptySet()
        val pm = ctx.packageManager
        val fresh = online.blackdemon.app.core.RU_APPS.keys.filter { it !in seen && runCatching { pm.getPackageInfo(it, 0) }.isSuccess }
        if (fresh.isEmpty() && prefs.str("ru_apps_seen") != null) return
        prefs.putStr("ru_apps_seen", (seen + fresh).joinToString(","))
        if (fresh.isEmpty()) return
        routing = routing.copy(bypassApps = routing.bypassApps + fresh)
        prefs.putStr("route_apps", routing.bypassApps.joinToString(","))
        XrayVpnService.setBypassApps(ctx, routing.bypassApps)
    }

    private suspend fun awaitForeground() { fg.first { it.isAtLeast(Lifecycle.State.STARTED) } }

    /** Цикл, который работает только при открытом экране, а в фоне спит без пробуждений. */
    private fun fgLoop(periodMs: Long, block: suspend () -> Unit): Job = viewModelScope.launch {
        delay(periodMs)
        while (true) { awaitForeground(); runCatching { block() }; delay(periodMs) }
    }

    private fun loop(periodMs: Long, block: suspend () -> Unit): Job = viewModelScope.launch {
        delay(periodMs)
        while (true) { runCatching { block() }; delay(periodMs) }
    }

    private suspend fun startup() {
        viewModelScope.launch { checkUpdates(manual = false) }
        viewModelScope.launch { loadPlans() }
        if (sub.link == null) return
        // VPN не работает при запуске — прошлая сессия закончилась, таймер начнётся заново
        if (XrayVpnService.realStatus() == "stopped") prefs.putLong("session_start", 0)
        // Быстрый запуск: подключаемся сразу по сохранённым серверам, а подписку, ноды и замеры
        // обновляем параллельно (если серверы изменятся — ядро перезапустится само).
        val canQuickStart = autoConnect && !connected && sub.nodes.isNotEmpty() && !sub.info.expired
        if (canQuickStart) connectJob = viewModelScope.launch { connect() }
        viewModelScope.launch { refreshSub(silent = true) } // автообновление подписки при каждом запуске
        viewModelScope.launch { pullNotices() }
        viewModelScope.launch { nodesNow(); syncNow() }
        if (!canQuickStart) {
            if (autoConnect && !connected) { refreshSub(silent = true); if (sub.nodes.isNotEmpty()) connectJob = viewModelScope.launch { connect() } }
            else measureNow()
        }
        viewModelScope.launch { delay(5_000); probeTransports() }
    }

    /** Возврат в приложение: обновить всё сразу. */
    fun onResume() = viewModelScope.launch {
        if (sub.link == null) return@launch
        // подписка: при каждом возвращении, если не обновлялась 10 мин
        if (sub.needsRefresh || System.currentTimeMillis() - sub.updatedAt > 600_000) refreshSub(silent = true)
        syncNow()
        // баланс/ранг могли измениться в боте или после оплаты — профиль всегда свежий
        runCatching { fetchAccount() }
        nodesNow()
        measureNow()
    }

    private fun onStatus(s: String) {
        // ядро поднялось, но трафик ещё не проверен — на экране остаётся «Подключение…»
        if (s == "connected" && confirming) { if (status != "connecting") { status = "connecting"; publish() }; return }
        status = s
        when (s) {
            "connected" -> {
                // Время сессии живёт в настройках: сворачивание, пересоздание экрана и внутренние
                // переподключения (смена сети, обновление подписки) не обнуляют таймер.
                if (connectedAt == null) {
                    connectedAt = prefs.long("session_start").takeIf { it > 0 } ?: System.currentTimeMillis().also { prefs.putLong("session_start", it) }
                }
                error = null
                viewModelScope.launch { delay(3000); measureNow() } // сразу живой пинг через ядро
                // связь только что проверена при подключении — второй раз не проверяем
                if (System.currentTimeMillis() - confirmedAt > 10_000) verifyAfterConnect()
            }
            "stopped" -> { finishSession(); connectedAt = null }
        }
        if (s == "connected" && sessRx < 0) startSession()
        activity = if (s == "connecting") activity.ifEmpty { "Подключаемся…" } else idleActivity()
        publish()
    }

    // ── синхронизация с панелью ──────────────────────────────

    /** Если в панели что-то изменилось (продление, сброс, серверы, отключение) — сразу обновляем. */
    fun syncWithPanel(force: Boolean = false) = viewModelScope.launch { syncNow(force) }

    private suspend fun syncNow(force: Boolean = false) {
        val link = sub.link ?: return
        if (syncLock.isLocked) return
        syncLock.withLock {
            try {
                val st = PanelApi.poll(link.shortId, uv, gv) ?: return@withLock
                if (st.refresh || force) {
                    refreshSub(silent = true)
                    uv = st.userVersion; gv = st.globalVersion
                    prefs.putInt("sync_uv", uv); prefs.putInt("sync_gv", gv)
                    fetchAccount()
                } else if (account == null) fetchAccount()
                if (st.lastNoticeId > notices.lastId) pullNotices()
                val msg = statusText[st.status]
                if (msg != null) {
                    error = msg
                    if (status != "stopped") disconnect()
                } else if (error in statusText.values) error = null
                publish()
            } catch (e: KeyRevokedException) {
                disconnect()
                sub.clear(); resetAccount()
                error = "Ключ сброшен или удалён. Откройте новый ключ из бота."
                publish()
            }
        }
    }

    private suspend fun fetchAccount() {
        val link = sub.link ?: return
        val res = PanelApi.account(link.shortId) ?: return
        account = res.first
        prefs.putStr("account", res.second)
    }

    fun refreshAccount() = viewModelScope.launch {
        try { fetchAccount() } catch (e: KeyRevokedException) { syncNow(force = true) }
        publish()
    }

    private fun resetAccount() {
        account = null; uv = 0; gv = 0
        prefs.remove("account", "sync_uv", "sync_gv")
    }

    /** Ноды из панели: онлайн и доступность. Изменился состав — сразу перекачиваем подписку. */
    fun refreshNodes() = viewModelScope.launch { nodesNow() }

    private suspend fun nodesNow() {
        val link = sub.link ?: return
        val res = PanelApi.nodes(link.shortId) ?: return
        nodeStats = res.first
        if (res.second != gv) syncNow(force = true)
        autoSelect()
        publish()
    }

    fun deleteDevice(hwid: String) = viewModelScope.launch {
        val link = sub.link ?: return@launch
        val ok = PanelApi.deleteDevice(link.shortId, hwid)
        _toast.tryEmit(if (ok) "Устройство отвязано" else "Не удалось отвязать")
        if (ok) refreshAccount()
    }

    /** Ранг с баланса — как в Mini App. Срок продлевается в панели, подписка подтягивается сразу. */

    fun buyFromBalance(plan: String) = viewModelScope.launch {
        val link = sub.link ?: return@launch
        if (buying != null) return@launch
        buying = plan; publish()
        val (ok, msg) = PanelApi.buy(ctx, link.shortId, plan)
        buying = null
        _toast.tryEmit(if (ok) "🌑 $msg" else msg)
        if (ok) { runCatching { fetchAccount() }; refreshSub(silent = true) }
        publish()
    }


    // ── подписка ─────────────────────────────────────────────
    /** null — успех, иначе текст ошибки. */
    suspend fun importKey(raw: String?): String? {
        val link = SubLink.parse(raw) ?: return "Это не ключ BlackDemon. Получите ключ в нашем Telegram-боте."
        busy = true; publish()
        return try {
            sub.setLink(link)
            resetAccount()
            error = null
            pinned = false; selected = ""
            syncNow(force = true)
            pullNotices()
            nodesNow()
            if (autoConnect && !connected) connect() else measureNow()
            null
        } catch (e: SubscriptionException) {
            e.message
        } finally {
            busy = false; publish()
        }
    }

    /** Ключ из deep link (бот / сайт) — результат показывается всплывающим сообщением. */
    fun importFromLink(raw: String) = viewModelScope.launch {
        _toast.tryEmit(importKey(raw) ?: "Ключ добавлен ✔")
    }

    fun logout() = viewModelScope.launch {
        disconnect()
        sub.clear(); notices.clear(); resetAccount()
        selected = ""; pinned = false
        prefs.remove("selected", "pinned")
        publish()
    }

    private suspend fun refreshSub(silent: Boolean = false) {
        try {
            if (!silent) act("Обновляем подписку…")
            val used = sub.nodes.filter { it.group == selected }.map(ConfigBuilder::fp).toSet()
            val changed = sub.refresh()
            // объявление панели (announce) → в колокольчик и системное уведомление, один раз
            sub.announce?.let { a ->
                if (a != prefs.str("announce_seen")) {
                    prefs.putStr("announce_seen", a)
                    val n = notices.addLocal("Объявление", a)
                    Notifier.show(ctx, n.title, n.body)
                }
            }
            if (selected !in groups) { pinned = false; selected = ""; autoSelect() }
            // Перезапуск только если изменились серверы ТЕКУЩЕЙ страны: новые страны и мелкие правки
            // подписки не рвут загрузки (иначе приложения видят «VPN переподключился»).
            val nowUsed = sub.nodes.filter { it.group == selected }.map(ConfigBuilder::fp).toSet()
            if (changed && connected && !confirming && nowUsed != used) { act("Серверы обновились — применяем"); restart() }
        } catch (e: SubscriptionException) {
            if (!silent || sub.nodes.isEmpty()) error = e.message
        }
        if (!silent || status != "connecting") act(idleActivity())
        publish()
    }

    fun refreshNow() = viewModelScope.launch {
        busy = true; publish()
        refreshSub()
        syncNow(force = true)
        measureNow()
        busy = false; publish()
    }

    private suspend fun pullNotices() {
        val fresh = notices.fetch(sub.link?.shortId)
        // приложение открыто — всплывающее окно в приложении; свёрнуто — всплывающее системное уведомление
        fresh.take(3).forEach {
            if (foreground && popups) _popup.tryEmit(it) else Notifier.show(ctx, it.title, it.body)
        }
        if (fresh.isNotEmpty()) publish()
    }

    private suspend fun periodic() {
        if (sub.link == null) return
        if (sub.needsRefresh) refreshSub(silent = true)
        pullNotices()
    }

    // ── подключение ──────────────────────────────────────────
    private var connectJob: Job? = null

    /** Кнопка питания: подключить / остановить. Остановка срабатывает в любом состоянии, даже во время подключения. */
    fun toggle() {
        if (status == "stopped" && connectJob?.isActive != true) {
            prefs.putLong("session_start", 0)   // новая сессия — только по нажатию пользователя
            connectJob = viewModelScope.launch { connect() }
        } else {
            connectJob?.cancel(); netJob?.cancel(); routeJob?.cancel()
            connectAfterPermission = false; confirming = false
            // ручной выбор страны действует до отключения — следующее подключение снова выбирает лучшую
            if (pinned) { pinned = false; prefs.putBool("pinned", false) }
            disconnect()
            prefs.putLong("session_start", 0)
            status = "stopped"; connectedAt = null; publish()
        }
    }

    suspend fun connect() {
        if (sub.nodes.isEmpty()) {
            refreshSub()
            if (sub.nodes.isEmpty()) return
        } else if (System.currentTimeMillis() - sub.updatedAt > 60_000) {
            // Подписку обновляем в фоне — подключение её не ждёт (раньше это стоило до 2,5 с на каждом нажатии).
            viewModelScope.launch { refreshSub(silent = true) }
        }
        val acc = account
        if (acc != null && !acc.active && statusText.containsKey(acc.status)) {
            status = "stopped"; error = statusText[acc.status]; publish(); return
        }
        if (sub.info.expired) {
            status = "stopped"; error = "Подписка закончилась. Продлите её в боте."; publish(); return
        }
        VpnService.prepare(ctx)?.let { intent ->
            status = "stopped"; publish()
            connectAfterPermission = true
            _vpnPermission.tryEmit(intent)
            return
        }
        status = "connecting"; error = null; confirming = true; publish()
        try {
            // «Подключено» показываем только когда через туннель реально прошёл запрос.
            // Протокол не пропускает трафик — сразу следующий (а все протоколы страны — другая страна),
            // без минутного ожидания сторожа.
            val ok = withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
                for (attempt in 0 until 3) {
                    connectInner()
                    if (status == "stopped") return@withTimeoutOrNull false
                    act(if (attempt == 0) "Проверяем связь…" else "Пробуем другой протокол…")
                    if (waitTraffic(if (attempt == 0) 9_000 else 7_000)) return@withTimeoutOrNull true
                    builder().members().firstOrNull()?.let {
                        optimizer.merge(mapOf(ConfigBuilder.fp(it) to null), net.kind.value.name)
                    }
                }
                false
            }
            confirming = false
            if (ok == true) { confirmedAt = System.currentTimeMillis(); onStatus("connected"); return }
            if (status == "stopped" && error != null) return
            disconnect()
            status = "stopped"; connectedAt = null
            error = "Сервер не пропускает трафик в этой сети. Нажмите ещё раз, выберите другую страну или включите «Белый список»."
            publish()
            probeTransports(force = true) // к следующему нажатию — свежая проверка всех протоколов
        } catch (e: kotlinx.coroutines.CancellationException) {
            confirming = false
            throw e
        } catch (e: Exception) {
            confirming = false
            android.util.Log.e("BlackDemon", "connect failed", e)
            status = "stopped"
            error = "Не удалось подключиться" + (e.message?.lineSequence()?.firstOrNull()?.take(140)?.let { ": $it" } ?: ". Попробуйте ещё раз.")
            publish()
        }
    }

    /** Ядро поднято и проверка трафика ещё идёт. */
    @Volatile private var confirming = false
    private var confirmedAt = 0L

    /** Ждём, пока через туннель пройдёт настоящий запрос. */
    private suspend fun waitTraffic(limitMs: Long): Boolean {
        val end = System.currentTimeMillis() + limitMs
        var started = false
        while (System.currentTimeMillis() < end) {
            when (XrayVpnService.realStatus()) {
                "connected" -> { started = true; if (quickCheck()) return true }
                "stopped" -> if (started || error != null) return false
            }
            delay(300)
        }
        return false
    }

    private suspend fun quickCheck(): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            online.blackdemon.app.core.LocalProxy.client(3_000)
                .newCall(okhttp3.Request.Builder().url("http://cp.cloudflare.com/generate_204").build())
                .execute().use { it.code in 200..399 }
        }.getOrDefault(false)
    }

    private val CONNECT_TIMEOUT_MS = 35_000L
    private var wlCheckedAt = 0L
    private var wlCheckedNet = ""

    private suspend fun connectInner() {
        // Быстрое подключение: если страна уже известна — не ждём замеров, они идут параллельно
        if (selected !in groups || pings.isEmpty() && !pinned && selected.isEmpty()) measureNow()
        else viewModelScope.launch { measureNow() }
        // IP серверов — параллельно с проверкой белых списков (обе задачи — до 2,5 с)
        act("Выбираем сервер по доступности, протоколу и пингу…")
        val resolving = viewModelScope.async { optimizer.resolve(sub.nodes) }
        // На мобильном интернете проверяем белые списки (результат помним 5 мин для этой сети)
        val netKey = net.kind.value.name
        if (net.isMobile && sub.nodes.any { it.isWl } &&
            (System.currentTimeMillis() - wlCheckedAt > 5 * 60_000 || wlCheckedNet != netKey)
        ) {
            whitelistMode = withTimeoutOrNull(2_000) { net.detectWhitelist() } ?: whitelistMode; wlCheckedAt = System.currentTimeMillis(); wlCheckedNet = netKey
        } else if (!net.isMobile) whitelistMode = false
        if (wlForce && sub.nodes.any { it.isWl }) whitelistMode = true
        withTimeoutOrNull(2_500) { resolving.await() }
        syncRuApps()
        selected = when {
            whitelistMode && isAvailable("wl") -> "wl"
            // выбранная вручную страна подключается всегда (даже если TCP-пинг не прошёл — DPI может резать только замер);
            // если она и правда мертва, автопроверка переключит позже
            pinned && selected in groups && !cutByNetwork(selected) -> selected
            pinned && selected in groups -> {
                // выбранная страна в этой сети не работает (оператор режет) — честно говорим и берём рабочую
                val alt = bestGroup()
                if (alt != null && alt != selected) _toast.tryEmit("${groupTitle(selected)} не работает в этой сети — подключаемся: ${groupTitle(alt)}")
                alt ?: selected
            }
            else -> bestGroup() ?: selected
        }
        if (selected !in groups) selected = groups.firstOrNull() ?: run {
            status = "stopped"; error = "В подписке нет доступных серверов"; publish(); return
        }
        prefs.putStr("selected", selected)
        act(if (whitelistMode) "Белые списки — подключаемся через мост…" else "Подключаемся: ${groupTitle(selected)}${pingOf(selected)}…")
        if (!geoReady) geoReady = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { XrayVpnService.ensureGeo(ctx) }
        val b = builder()
        val mtu = TUN_MTU
        kotlinx.coroutines.currentCoroutineContext().ensureActive() // пользователь успел нажать «стоп»
        XrayVpnService.start(ctx, b.build(), b.tunnelYaml(mtu), mtu)
        publish()
    }

    /** Ответ на системный запрос разрешения VPN. */
    fun onVpnPermission(granted: Boolean) = viewModelScope.launch {
        if (granted && connectAfterPermission) { connectJob = viewModelScope.launch { connect() } }
        else if (!granted) { error = "Разрешите создание VPN-подключения"; publish() }
        connectAfterPermission = false
    }

    fun disconnect() = XrayVpnService.stop(ctx)

    fun dismissError() { error = null; publish() }

    private suspend fun restart() {
        disconnect()
        // ждём фактической остановки сервиса, а не фиксированную паузу
        withTimeoutOrNull(3_000) { VpnStatusBus.status.first { it == "stopped" } }
        delay(150)
        connect()
    }

    /** Пользователь сам выбрал страну — закрепляем. */
    fun chooseCountry(g: String) = viewModelScope.launch {
        pinned = true
        prefs.putBool("pinned", true)
        act("Подключаемся: ${groupTitle(g)} — подбираем протокол…")
        applySelected(g) // при включённом VPN — переподключение к новой стране
        // выбрал — сразу подключаемся; протокол (Reality/XHTTP/дробление) выбирается по проверкам в этой сети
        if (status == "stopped" && sub.link != null) connect()
    }

    /** Вернуть автоматический выбор лучшей страны. */
    fun unpin() = viewModelScope.launch {
        pinned = false
        prefs.putBool("pinned", false)
        autoSelect(force = true)
        publish()
    }

    private suspend fun applySelected(g: String) {
        selected = g
        deadStrikes = 0; betterStrikes = 0
        prefs.putStr("selected", g); prefs.putBool("pinned", pinned)
        publish()
        if (connected) restart() // Xray: новая страна = перезапуск ядра (около секунды)
    }

    // ── маршрутизация ────────────────────────────────────────
    private var routeJob: Job? = null

    private fun applyRouting(r: Routing) {
        routing = r
        prefs.putStr("route_mode", r.mode.name)
        prefs.putStr("route_direct", r.directDomains.joinToString("\n"))
        prefs.putStr("route_proxy", r.proxyDomains.joinToString("\n"))
        prefs.putStr("route_apps", r.bypassApps.joinToString(","))
        XrayVpnService.setBypassApps(ctx, r.bypassApps)
        publish()
        // несколько быстрых изменений подряд — один перезапуск
        routeJob?.cancel()
        routeJob = viewModelScope.launch { delay(800); if (connected) restart() }
    }

    fun setRouteMode(m: RouteMode) = applyRouting(routing.copy(mode = m))
    fun setDirectDomains(text: String) = applyRouting(routing.copy(directDomains = Routing.parseDomains(text)))
    fun setProxyDomains(text: String) = applyRouting(routing.copy(proxyDomains = Routing.parseDomains(text)))
    fun setBypassApp(pkg: String, on: Boolean) =
        applyRouting(routing.copy(bypassApps = if (on) routing.bypassApps + pkg else routing.bypassApps - pkg))
    fun setBypassApps(pkgs: Set<String>) = applyRouting(routing.copy(bypassApps = pkgs))

    fun setNotifyStatus(v: Boolean) { prefs.putBool("notify_status", v); notifyStatus = v; publish() }

    fun setPopups(v: Boolean) { prefs.putBool("notice_popups", v); popups = v; publish() }

    fun setAutoConnect(v: Boolean) { autoConnect = v; prefs.putBool("auto_connect", v); publish() }

    /** Ссылка моста White list (vless://… или https-подписка). Пустая — удалить. */
    fun setWlLink(text: String) = viewModelScope.launch {
        try {
            val n = sub.setWlLink(text)
            _toast.tryEmit(if (n == 0) "Мост White list удалён" else "Мост White list сохранён: серверов — $n")
            if (n > 0) setWhitelistForce(true) else { wlForce = false; prefs.putBool("wl_force", false); publish() }
        } catch (e: SubscriptionException) {
            _toast.tryEmit(e.message ?: "Не удалось сохранить ссылку")
        }
    }

    // ── диагностика и логи
    private var lastDiag: online.blackdemon.app.data.Diagnostics.Report? = null

    fun runDiagnostics(onProgress: (Int, Int) -> Unit, done: (online.blackdemon.app.data.Diagnostics.Report) -> Unit) = viewModelScope.launch {
        val wl = runCatching { net.detectWhitelist() }.getOrDefault(false)
        val r = online.blackdemon.app.data.Diagnostics.run(ctx, sub.nodes, net.isMobile, wl, onProgress)
        lastDiag = r
        // результаты сразу учитываются автовыбором: нерабочие в этой сети страны обходятся
        optimizer.merge(r.countries.flatMap { it.checks }.associate { ConfigBuilder.fp(it.node) to it.vpn.ms?.takeIf { _ -> it.vpn.ok } },
            net.kind.value.name)
        autoSelect(); publish()
        android.util.Log.i("BlackDemon", online.blackdemon.app.data.Diagnostics.sanitize(r.text()))
        done(r)
    }

    fun sendLogs(note: String, done: (Boolean, String) -> Unit) = viewModelScope.launch {
        val id = sub.link?.shortId ?: return@launch done(false, "Нет ключа")
        val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            online.blackdemon.app.data.Diagnostics.sanitize(lastDiag?.text().orEmpty()) +
                "\n\n=== Состояние ===\nстатус=$status страна=$selected закреплена=$pinned мост=$whitelistMode сеть=${net.kind.value}" +
                " ошибка=${error.orEmpty()}\n\n=== Логи ===\n" + online.blackdemon.app.data.Diagnostics.collectLogs()
        }
        val (ok, msg) = PanelApi.supportLogs(id, text, note)
        done(ok, msg)
    }

    /** Ключ подписки — для чата поддержки. */
    fun subId(): String? = sub.link?.shortId

    /** Переключатель «White list» на главной: принудительно через мост белых списков. */
    fun setWhitelistForce(v: Boolean, route: String? = null) = viewModelScope.launch {
        if (v && (sub.nodes.none { it.isWl } || pings["wl"] == null)) { _toast.tryEmit("Сервер белых списков сейчас недоступен"); return@launch }
        route?.let { wlRoute = it; prefs.putStr("wl_route", it) }
        wlForce = v; prefs.putBool("wl_force", v)
        if (!v) { whitelistMode = false; wlCheckedAt = 0 } else if (sub.nodes.any { it.isWl }) whitelistMode = true
        publish()
        if (connected) restart()
    }

    fun setMobileBoost(v: Boolean) = viewModelScope.launch {
        mobileBoost = v; prefs.putBool("mobile_boost", v); publish()
        if (connected) restart()
    }

    // ── пинг и автоматический выбор страны ───────────────────
    /** Живой замер: при VPN — URL-тест через ядро, без VPN — TCP до серверов. */
    fun measure() = viewModelScope.launch { measureNow() }

    private suspend fun measureNow() {
        if (sub.nodes.isEmpty() || measureLock.isLocked) return
        measureLock.withLock {
            if (!connected) act("Проверяем доступность серверов…")
            val p = Latency.tcpProbe(sub.nodes).toMutableMap()
            // при VPN — для текущей страны показываем реальную задержку через туннель
            if (connected && selected in groups) {
                val rd = Latency.realDelay()
                if (rd != null) p[selected] = rd
                onHealth(rd != null || tunnelAlive())
            }
            pings = p
            monitorCountries()
            autoSelect()
            if (status != "connecting") activity = idleActivity()
            publish()
        }
    }

    // ── мониторинг: транспорт, страны, сбои ───────────────────
    private val bestTransport = HashMap<String, String>()        // страна → отпечаток лучшего транспорта
    private val countryUp = HashMap<String, Boolean>()            // последнее подтверждённое состояние
    private val countryStrikes = HashMap<String, Int>()
    private var healthFails = 0
    private var lastHealRestart = 0L
    private var healNotified = false

    /** Понятное имя транспорта: reality-tcp → «Reality», tls-xhttp → «XHTTP» … */
    private fun transportName(kind: String): String {
        val (sec, net) = kind.substringBefore('-') to kind.substringAfter('-')
        val n = when (net) { "tcp", "raw" -> "TCP"; "xhttp" -> "XHTTP"; "grpc" -> "gRPC"; "ws" -> "WebSocket"; "httpupgrade" -> "HTTPUpgrade"; else -> net }
        return when (sec) { "reality" -> if (n == "TCP") "Reality" else "Reality $n"; "tls" -> "$n + TLS"; else -> n }
    }

    /** Лучший транспорт страны сменился (по реальным проверкам) — сообщаем. */
    private fun checkTransportChange() {
        val rank = optimizer.rank
        sub.nodes.groupBy { it.group }.forEach { (g, ns) ->
            val best = ns.filter { rank[ConfigBuilder.fp(it)] != null }.minByOrNull { rank[ConfigBuilder.fp(it)]!! } ?: return@forEach
            val fp = ConfigBuilder.fp(best)
            val prev = bestTransport.put(g, fp)
            if (prev != null && prev != fp && g == selected) {
                val old = ns.firstOrNull { ConfigBuilder.fp(it) == prev }?.transport?.let(::transportName) ?: "прежний"
                val now = transportName(best.transport)
                if (old != now) Notifier.status(
                    ctx, "transport-$g", "Транспорт: $now",
                    "${groupTitle(g)}: $old сейчас работает хуже — используем $now (${rank[fp]} мс).",
                )
                if (connected) viewModelScope.launch { restart() } // сразу на лучший транспорт
            }
        }
    }

    /** Мониторинг стран: недоступна / снова доступна (подтверждаем двумя замерами подряд). */
    private fun monitorCountries() {
        for (g in groups) {
            if (!pings.containsKey(g)) continue
            val up = isAvailable(g) && pings[g] != null
            val known = countryUp[g]
            if (known == null) { countryUp[g] = up; continue }
            if (up == known) { countryStrikes[g] = 0; continue }
            val n = (countryStrikes[g] ?: 0) + 1
            countryStrikes[g] = n
            if (n < 2) continue
            countryUp[g] = up; countryStrikes[g] = 0
            val name = groupTitle(g)
            if (up) Notifier.status(ctx, "country-$g", "$name снова доступна", "Серверы отвечают${pings[g]?.let { ", пинг $it мс" } ?: ""}.")
            else Notifier.status(
                ctx, "country-$g", "$name недоступна",
                if (g == selected && connected) "Ищем другую страну для подключения…" else "Серверы не отвечают — приложение не будет её выбирать.",
            )
        }
    }

    private var verifyJob: Job? = null

    /**
     * «Подключено» ещё не значит «работает»: оператор может пропустить рукопожатие, но резать трафик.
     * Через 4 и 8 с после подключения делаем настоящий запрос через туннель; оба не прошли —
     * сразу перепроверяем протоколы в этой сети и переподключаемся на рабочий (без ожидания минут).
     */
    private fun verifyAfterConnect() {
        verifyJob?.cancel()
        verifyJob = viewModelScope.launch {
            delay(4_000)
            if (!connected || tunnelAlive()) return@launch
            delay(4_000)
            if (!connected || tunnelAlive()) return@launch
            healNow("Сервер не пропускает трафик — подбираем рабочий…")
        }
    }

    private var healing = false
    private var bgTick = 0
    private var aliveRx = -1L

    /**
     * Идёт ли трафик через туннель. Переподключение рвёт загрузки (Chrome пишет «VPN может быть включён»),
     * поэтому «мёртвым» считаем туннель только если не прошли ОБЕ проверки (ядро и второй адрес через прокси)
     * и при этом через приложение не прокачалось заметного трафика.
     */
    private suspend fun tunnelAlive(): Boolean {
        val rx = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid())
        val flowing = aliveRx >= 0 && rx - aliveRx > 2L * 1024 * 1024
        aliveRx = rx
        if (flowing) return true
        if (Latency.realDelay() != null) return true
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                online.blackdemon.app.core.LocalProxy.client(6_000)
                    .newCall(okhttp3.Request.Builder().url("http://cp.cloudflare.com/generate_204").build())
                    .execute().use { it.code in 200..399 }
            }.getOrDefault(false)
        }
    }

    /** Немедленное лечение: свежая проверка всех протоколов в этой сети и переподключение на лучший. */
    private suspend fun healNow(text: String) {
        if (healing) return
        healing = true
        try {
            lastHealRestart = System.currentTimeMillis(); healthFails = 0; healNotified = true
            act(text); _toast.tryEmit(text)
            Notifier.status(ctx, "health", "Нет связи через VPN", "Подбираем рабочий сервер и протокол…", minGapMs = 0)
            optimizer.invalidate()
            optimizer.probe(sub.nodes, mobileMode, net.kind.value.name, true, netTune)
            if (connected || status == "connecting") restart()
        } finally { healing = false }
    }

    /** Связь через VPN: 3 неудачных проверки подряд (~20 с) — уведомляем и переподключаемся. */
    private fun onHealth(ok: Boolean) {
        if (ok) {
            if (healNotified) Notifier.status(ctx, "health", "Соединение восстановлено", "VPN снова работает${selected.takeIf { it.isNotEmpty() }?.let { " · " + groupTitle(it) } ?: ""}.", minGapMs = 0)
            healthFails = 0; healNotified = false
            return
        }
        if (++healthFails < 3) return
        healthFails = 0
        if (System.currentTimeMillis() - lastHealRestart < 300_000) return
        lastHealRestart = System.currentTimeMillis()
        healNotified = true
        viewModelScope.launch { healNow("Нет связи через VPN — переподключаемся…") }
    }

    /** Все протоколы страны проверены ядром в этой сети и ни один не прошёл (оператор режет соединение). */
    private fun cutByNetwork(g: String): Boolean {
        val ns = sub.nodes.filter { it.group == g }
        if (ns.isEmpty() || optimizer.rankNetwork != net.kind.value.name) return false
        val keys = ns.map { ConfigBuilder.fp(it) }
        // обычные варианты все проверены, и ни один проверенный (включая «дроблёные») не прошёл
        val plainChecked = ns.filterNot(ConfigBuilder::isFrag).all { optimizer.rank.containsKey(ConfigBuilder.fp(it)) }
        return plainChecked && keys.none { optimizer.rank[it] != null } &&
            ns.filter(ConfigBuilder::isFrag).all { optimizer.rank.containsKey(ConfigBuilder.fp(it)) }
    }

    /** Доступна ли страна: отвечает на пинг, её ноды онлайн и сеть не режет её протоколы. */
    fun isAvailable(g: String): Boolean {
        if (g.isEmpty() || g !in groups) return false
        if (cutByNetwork(g)) return false
        val stat = nodeStats[if (g == "wl") "WL" else g.removePrefix("c-")]
        if (stat != null && !stat.available) return false
        return !pings.containsKey(g) || pings[g] != null
    }

    /** Скорость загрузки по странам (байт/с, сглаженная), замеряется во время работы VPN. */
    private val groupSpeed = mutableMapOf<String, Double>()

    /**
     * Оценка страны (меньше — лучше): пинг + нагрузка серверов − бонус за скорость.
     *  • нагрузка: пользователи онлайн на один сервер, до +120 мс;
     *  • скорость: каждые 10 Мбит/с — минус 15 мс, до −90 мс.
     * Пользователь видит только итог — страну, к которой подключились.
     */
    private fun score(g: String): Double {
        val ping = pings[g] ?: return Double.MAX_VALUE
        val stat = nodeStats[if (g == "wl") "WL" else g.removePrefix("c-")]
        val load = stat?.let { (it.online.toDouble() / it.nodes.coerceAtLeast(1)) * 0.6 }?.coerceAtMost(120.0) ?: 0.0
        val mbps = (groupSpeed[g] ?: 0.0) * 8 / 1_000_000
        val bonus = (mbps / 10 * 15).coerceAtMost(90.0)
        // транспорт: реальная задержка через лучший протокол страны (проверка ядром).
        // Все протоколы страны не прошли проверку — страна в конце списка.
        val ns = sub.nodes.filter { it.group == g }
        val probed = ns.filter { optimizer.rank.containsKey(ConfigBuilder.fp(it)) }
        val real = probed.mapNotNull { optimizer.rank[ConfigBuilder.fp(it)] }.minOrNull()
        if (probed.isNotEmpty() && probed.size == ns.size && real == null) return 100_000.0 + ping
        val latency = if (real != null) ping * 0.4 + real * 0.6 else ping.toDouble()
        return latency + load - bonus
    }

    /** Лучшая страна: доступная, по пингу, нагрузке и скорости. Мост — только если страны недоступны. */
    private fun bestGroup(): String? {
        val gs = groups
        val best = gs.filter { it != "wl" && isAvailable(it) && pings[it] != null }.minByOrNull { score(it) }
        if (best != null) return best
        if (isAvailable("wl") && pings["wl"] != null) return "wl"
        return gs.firstOrNull { isAvailable(it) } ?: gs.firstOrNull()
    }

    /**
     * • выбранная страна недоступна 2 замера подряд → лучшая (даже если закреплена);
     * • не закреплена и другая стабильно быстрее (на 30% и 40 мс, 3 замера) → тихий переход.
     */
    private suspend fun autoSelect(force: Boolean = false) {
        val best = bestGroup() ?: return
        if (selected.isEmpty() || selected !in groups || (force && !pinned)) { applySelected(best); return }
        if (best == selected) { deadStrikes = 0; betterStrikes = 0; return }
        if (!isAvailable(selected)) {
            if (++deadStrikes >= 2) {
                val from = groupTitle(selected)
                applySelected(best)
                if (connected) Notifier.status(ctx, "switch", "$from недоступна", "Переключились на ${groupTitle(best)}")
            }
            return
        }
        deadStrikes = 0
        if (pinned) return
        if (!connected) { applySelected(best); return } // без VPN просто показываем лучшую
        val cur = score(selected); val b = score(best)
        if (cur != Double.MAX_VALUE && b != Double.MAX_VALUE && b < cur * 0.7 && cur - b >= 40) {
            if (++betterStrikes >= 5) applySelected(best) // ~30 с стабильно лучше — переходим
        } else betterStrikes = 0
    }

    private var netJob: Job? = null

    /**
     * Смена Wi-Fi ↔ мобильная. Старые соединения после смены сети мертвы (их сокеты привязаны к прежней сети) —
     * быстрый перезапуск ядра восстанавливает всё за ~1 с вместо долгих таймаутов в приложениях.
     * Ждём 1,5 с, чтобы не дёргаться при кратком пропадании Wi-Fi.
     */
    private fun onNetChange() {
        publish()
        netJob?.cancel()
        netJob = viewModelScope.launch {
            delay(1_500)
            if (net.kind.value == NetKind.NONE) return@launch
            optimizer.invalidate(); wlCheckedAt = 0
            act("Сеть: ${net.profile.value.label} — ${net.profile.value.hint}, подбираем сервер…")
            // Wi-Fi ↔ мобильная: приоритет стран другой — выбираем заново (если страна не закреплена);
            // applySelected сам перезапускает ядро, иначе перезапускаем здесь
            val pick = if (pinned) null else bestGroup()?.takeIf { it != selected && isAvailable(it) }
            if (pick != null) applySelected(pick) else if (connected) restart()
            measureNow()
            probeTransports(force = true)
        }
    }

    private var profileJob: Job? = null
    private var lastRetune = 0L

    /**
     * Профиль сети сменился внутри того же типа (LTE ↔ 5G ↔ 3G, сильный ↔ слабый Wi-Fi):
     * ждём, пока сеть устоится (15 с), и перестраиваем параметры соединения. Не чаще раза в 2 мин,
     * чтобы не рвать соединения на «скачущем» сигнале. Смену Wi-Fi ↔ мобильная ведёт onNetChange.
     */
    private fun onProfileChange(p: online.blackdemon.app.data.NetProfile) {
        publish()
        if (p == online.blackdemon.app.data.NetProfile.NONE) return
        val kindAt = net.kind.value
        profileJob?.cancel()
        profileJob = viewModelScope.launch {
            delay(15_000)
            if (net.kind.value != kindAt || net.profile.value != p || !mobileBoost) return@launch
            if (netJob?.isActive == true) return@launch
            if (System.currentTimeMillis() - lastRetune < 120_000) return@launch
            lastRetune = System.currentTimeMillis()
            act("Сеть: ${p.label} — ${p.hint}")
            if (connected) restart()
        }
    }

    // ── уведомления ─────────────────────────────────────────
    fun markNoticesRead() { notices.markAllRead(); publish() }
    fun removeNotice(id: Int) { notices.remove(id); publish() }
    fun clearNotices() { notices.clear(); publish() }

    // ── обновление приложения ───────────────────────────────
    /**
     * Проверка обновлений (свой сервис обновлений app.blackdemon.online).
     * Автоматически: нашли версию → фоновая загрузка и установка (на Wi-Fi сразу, на мобильной — по уведомлению).
     * Вручную (кнопка «Проверить»): сразу качаем и ставим, с прогрессом на экране.
     */
    fun checkUpdatesNow() = viewModelScope.launch { checkUpdates(manual = true) }

    private suspend fun checkUpdates(manual: Boolean) {
        if (updateChecking || updateProgress != null) return
        updateChecking = true; publish()
        val u = runCatching { Updater.check() }.getOrNull()
        updateChecking = false
        update = u
        latestVersion = u?.versionName ?: online.blackdemon.app.BuildConfig.VERSION_NAME
        publish()
        when {
            u != null && manual -> installUpdate()
            u != null -> online.blackdemon.app.update.UpdateWorker.now(ctx, force = false)
            manual -> _toast.tryEmit("У вас последняя версия ${online.blackdemon.app.BuildConfig.VERSION_NAME}")
        }
    }

    // ── история подключений и статистика сессии

    private fun uidBytes(): Pair<Long, Long> {
        val uid = android.os.Process.myUid()
        return android.net.TrafficStats.getUidRxBytes(uid) to android.net.TrafficStats.getUidTxBytes(uid)
    }

    private fun startSession() {
        val (rx, tx) = uidBytes(); sessRx = rx; sessTx = tx; sessCountry = selected
    }

    private fun finishSession() {
        if (sessRx < 0) return
        val (rx, tx) = uidBytes()
        val start = connectedAt ?: System.currentTimeMillis()
        val e = online.blackdemon.app.data.Session(start, System.currentTimeMillis(), sessCountry,
            (rx - sessRx).coerceAtLeast(0), (tx - sessTx).coerceAtLeast(0))
        if (e.endMs - e.startMs > 5_000) { history = (listOf(e) + history).take(30); online.blackdemon.app.data.Session.save(prefs, history) }
        sessRx = -1; sessTx = -1
    }

    private fun sessionBytes(): Pair<Long, Long> {
        if (sessRx < 0) return 0L to 0L
        val (rx, tx) = uidBytes(); return (rx - sessRx).coerceAtLeast(0) to (tx - sessTx).coerceAtLeast(0)
    }



    private fun sampleSpeed() {
        val uid = android.os.Process.myUid()
        val rx = android.net.TrafficStats.getUidRxBytes(uid)
        val tx = android.net.TrafficStats.getUidTxBytes(uid)
        if (rx < 0 || tx < 0) return
        if (lastRx >= 0) {
            downHist.addLast((rx - lastRx).coerceAtLeast(0)); upHist.addLast((tx - lastTx).coerceAtLeast(0))
            // скорость страны: учитываем только реальную загрузку (>256 КБ/с), простой не портит оценку
            val d = downHist.last()
            if (d > 256 * 1024 && selected.isNotEmpty()) {
                val old = groupSpeed[selected]
                groupSpeed[selected] = if (old == null) d.toDouble() else old * 0.8 + d * 0.2
            }
            while (downHist.size > 60) downHist.removeFirst()
            while (upHist.size > 60) upHist.removeFirst()
            publish()
        }
        lastRx = rx; lastTx = tx
    }

    // ── тарифы ───────────────────────────────────────────────
    fun loadPlansNow() = viewModelScope.launch { loadPlans() }

    private suspend fun loadPlans() {
        PanelApi.plans(sub.link?.shortId)?.let { plans = it; publish() }
    }
    fun installUpdate() = viewModelScope.launch {
        val u = update ?: return@launch
        updateProgress = 0f; publish()
        try {
            if (!Updater.sameSigner(ctx, u)) {
                ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(online.blackdemon.app.core.BD.APP_SITE))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            } else {
                val file = Updater.download(ctx, u) { p -> updateProgress = p; publish() }
                Updater.install(ctx, file, interactive = true)
            }
        } catch (e: Exception) {
            error = e.message
        }
        updateProgress = null; publish()
    }

}
