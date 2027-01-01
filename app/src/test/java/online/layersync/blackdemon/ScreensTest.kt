package online.layersync.blackdemon

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.channels.Channel
import online.layersync.blackdemon.data.*
import online.layersync.blackdemon.ui.BlackDemonApp
import online.layersync.blackdemon.ui.BlackDemonTheme
import online.layersync.blackdemon.ui.Sheet
import online.layersync.blackdemon.vpn.Status
import online.layersync.blackdemon.vpn.VpnInfo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as Robo
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Robo(sdk = [35], qualifiers = "w400dp-h866dp-night-420dpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()
    private val now = System.currentTimeMillis()
    private val ts = 1798700000L

    private val full = AppState(hasKey = true, version = "29.0.0", versionCode = 290000,
        account = Account("Demon", "ACTIVE", 1801000000, 48L shl 30, 200L shl 30, 3, listOf(Device("a", "Samsung Galaxy S24", "Android", ts), Device("b", "Xiaomi 14", "Android", ts)), true, 340, 27, true, 2, 1, 7),
        countries = listOf(Country("Германия", "DE", false), Country("Канада", "CA", false), Country("Польша", "PL", true)),
        plans = Plans(listOf(Plan("1", "Imp", 30, 299, 0, 1), Plan("2", "Demon", 90, 799, 0, 3), Plan("3", "Archdemon", 365, 2490, 0, 5)), listOf("yookassa", "cryptopay")),
        news = listOf(NewsItem(2, "Новые серверы в Канаде", "Добавили второй узел. Подключение выбирается автоматически, ничего менять не нужно.", "https://blackdemon.online", ts, true),
            NewsItem(1, "Серверы", "Происходит наладка и оптимизация соединения.", "", ts - 900000, false)), newsSeen = 1,
        notices = listOf(Notice(3, "Подписка заканчивается", "Осталось дней: 3. Продлить можно в приложении, боте или на сайте.", ts)),
        chat = Chat(listOf(ChatMsg(1, true, "Здравствуйте. На улице пропадает связь, оператор Билайн.", ts), ChatMsg(2, false, "Добрый день. Отправьте отчёт из настроек VPN, посмотрим маршрут.", ts + 400), ChatMsg(3, true, "Отправил", ts + 600)), "Обычно отвечаем в течение нескольких часов", true),
        usage = listOf(3, 5, 2, 8, 6, 9, 4, 7, 11, 6, 8, 10, 5, 7).mapIndexed { i, g -> "2026-12-%02d".format(18 + i) to (g.toLong() shl 29) },
        config = AppConfig("https://t.me/blackdemon_support", "https://blackdemon.online/terms", "", "", listOf("yookassa", "cryptopay"), 50, 50000),
        history = listOf(Payment("Demon", 799, ts, true)))
    private val upd = full.copy(version = "28.5.0", versionCode = 280500, release = Release(290000, "29.0.0", "https://x/y.apk", "0".repeat(64), 62L shl 20, "Новый дизайн\nСтабильная связь в мобильной сети\nНовости, поддержка и оплата в приложении", 0, "2027-01-01"))
    private val on = VpnInfo(Status.ON, now - 4_521_000, "Германия", 64)

    private fun shot(name: String, s: AppState, v: VpnInfo = VpnInfo(), tab: Int = 0, sheet: Sheet = Sheet.NONE, openTab: String = "") {
        rule.mainClock.autoAdvance = false
        rule.setContent { BlackDemonTheme { BlackDemonApp(s, v, object : Actions {}, Channel(), openTab, tab, sheet) } }
        rule.mainClock.advanceTimeBy(2_600)
        rule.onRoot().captureRoboImage("build/shots/$name.png")
    }

    @Test fun homeOn() = shot("01-home-on", full, on)
    @Test fun homeOff() = shot("02-home-off", upd)
    @Test fun reconnecting() = shot("03-reconnecting", full, on.copy(status = Status.RECONNECTING))
    @Test fun news() = shot("04-news", full, on, 1)
    @Test fun update() = shot("05-update", upd, on, openTab = "updates")
    @Test fun support() = shot("06-support", full, on, 2)
    @Test fun profile() = shot("07-profile", full, on, 3)
    @Test fun countries() = shot("08-countries", full, on, 0, Sheet.COUNTRIES)
    @Test fun plans() = shot("09-plans", full, on, 3, Sheet.PLANS)
    @Test fun settings() = shot("10-settings", full, on, 3, Sheet.SETTINGS)
    @Test fun welcome() = shot("11-welcome", AppState())
    @Test fun question() = shot("12-key-question", full.copy(pendingKey = "x"), on)
    @Test fun topup() = shot("14-topup", full, on, 3, Sheet.TOPUP)
    @Test @Robo(qualifiers = "w320dp-h568dp-night-320dpi") fun small() = shot("13-small", upd, on)
    @Test @Robo(qualifiers = "w320dp-h568dp-night-320dpi") fun smallProfile() = shot("15-small-profile", full, on, 3)
    @Test fun supportEmpty() = shot("16-support-empty", full.copy(chat = Chat(emptyList(), "", false)), on, 2)
}
