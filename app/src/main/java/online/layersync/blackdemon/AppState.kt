package online.layersync.blackdemon

import androidx.compose.ui.graphics.ImageBitmap
import online.layersync.blackdemon.data.*

data class AppItem(val pkg: String, val label: String, val icon: ImageBitmap?)
data class Country(val title: String, val code: String, val down: Boolean)

data class AppState(
    val hasKey: Boolean = false,
    val loading: Boolean = false,
    val account: Account? = null,
    val offline: Boolean = false,
    val countries: List<Country> = emptyList(),
    val place: String = "",
    val plans: Plans? = null,
    val news: List<NewsItem> = emptyList(),
    val newsSeen: Long = 0,
    val notices: List<Notice> = emptyList(),
    val noticeSeen: Long = 0,
    val chat: Chat? = null,
    val sending: Boolean = false,
    val usage: List<Pair<String, Long>> = emptyList(),
    val history: List<Payment> = emptyList(),
    val config: AppConfig? = null,
    val release: Release? = null,
    val download: Download = Download.Idle,
    val checking: Boolean = false,
    val busy: Boolean = false,
    val ruDirect: Boolean = true,
    val appMode: String = "off",
    val bypass: Set<String> = emptySet(),
    val only: Set<String> = emptySet(),
    val apps: List<AppItem> = emptyList(),
    val pendingKey: String = "",
    val version: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
) {
    val update: Release? get() = release?.takeIf { it.code > versionCode }
    val mustUpdate: Boolean get() = (release?.minCode ?: 0) > versionCode && update != null
    val unread: Int get() = news.count { it.id > newsSeen } + notices.count { it.id > noticeSeen }
}

/** Всё, что умеет интерфейс. Экраны не знают про сеть и службу. */
interface Actions {
    fun toggleVpn() {}
    fun open(url: String) {}
    fun telegram() {}
    fun paste() {}
    fun addKey(text: String) {}
    fun acceptKey(yes: Boolean) {}
    fun trial() {}
    fun refresh() {}
    fun pickCountry(title: String) {}
    fun seenNews() {}
    fun seenNotices() {}
    fun loadChat() {}
    fun send(text: String, done: () -> Unit) {}
    fun diagnostics() {}
    fun buy(plan: Plan, fromBalance: Boolean, provider: String) {}
    fun topup(amount: Int, provider: String) {}
    fun promo(code: String, done: () -> Unit) {}
    fun autorenew(on: Boolean) {}
    fun removeDevice(d: Device) {}
    fun checkUpdate() {}
    fun downloadUpdate() {}
    fun installUpdate() {}
    fun ruDirect(on: Boolean) {}
    fun appMode(mode: String) {}
    fun toggleApp(pkg: String) {}
    fun loadApps() {}
    fun battery() {}
    fun vpnSettings() {}
    fun logout() {}
}
