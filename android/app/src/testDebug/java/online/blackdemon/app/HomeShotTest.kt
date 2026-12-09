package online.blackdemon.app

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import online.blackdemon.app.data.Account
import online.blackdemon.app.data.NetProfile
import online.blackdemon.app.ui.BlackDemonTheme
import online.blackdemon.app.ui.HomeScreen3
import online.blackdemon.app.ui.TrafficScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Снимки главного экрана в разных состояниях — CI выкладывает их рядом с APK. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi", application = android.app.Application::class)
class HomeShotTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val out = File(System.getenv("SHOTS_DIR") ?: "build/shots").apply { mkdirs() }

    /** ViewModel без запуска (экрану он нужен только для обработчиков нажатий). */
    private val vm: AppViewModel by lazy {
        val cls = Class.forName("sun.misc.Unsafe")
        val u = cls.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        cls.getMethod("allocateInstance", Class::class.java).invoke(u, AppViewModel::class.java) as AppViewModel
    }

    private fun state(status: String) = UiState(
        hasKey = true, status = status, groups = listOf("c-DE", "c-PL", "c-CA"), selected = "c-DE", best = "c-DE",
        pings = mapOf("c-DE" to 60, "c-PL" to 48, "c-CA" to 140), netProfile = NetProfile.LTE,
        connectedAt = if (status == "connected") System.currentTimeMillis() - 754_000 else null,
        speedDown = if (status == "connected") 2_900_000 else 0, speedUp = if (status == "connected") 410_000 else 0,
        downHistory = if (status == "connected") List(60) { (1_000_000 + 900_000 * kotlin.math.sin(it * 0.4)).toLong() } else emptyList(),
        upHistory = if (status == "connected") List(60) { (200_000 + 150_000 * kotlin.math.sin(it * 0.3)).toLong() } else emptyList(),
        sessionDown = 412_000_000, sessionUp = 38_000_000,
        account = Account(status = "ACTIVE", expireAt = null, daysLeft = 23, usedBytes = 48_300_000_000, limitBytes = 200_000_000_000,
            deviceLimit = 3, devices = emptyList(), plans = emptyList(), renewUrl = ""),
    )

    private fun shot(name: String, ms: Long, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { BlackDemonTheme { content() } }
        rule.mainClock.advanceTimeBy(ms)
        rule.runOnIdle { }
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(bmp)) }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun homeOff() = shot("home_off", 1_200) { HomeScreen3(state("stopped"), vm) {} }
    @Test fun homeOn() = shot("home_on", 2_600) { HomeScreen3(state("connected"), vm) {} }
    @Test fun homeConnecting() = shot("home_connecting", 900) { HomeScreen3(state("connecting"), vm) {} }
    @Test @Config(sdk = [34], qualifiers = "w393dp-h1900dp-xxhdpi", application = android.app.Application::class)
    fun profile() = shot("profile", 500) { online.blackdemon.app.ui.SettingsScreen(state("connected"), vm, {}, {}) }
    @Test @Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi", application = android.app.Application::class)
    fun prefs() = shot("prefs", 500) { online.blackdemon.app.ui.PrefsScreen(state("connected"), vm, {}, {}) }
    @Test @Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi", application = android.app.Application::class)
    fun protect() = shot("protect", 500) { online.blackdemon.app.ui.ProtectScreen(state("connected"), vm, {}, {}) }
    @Test fun traffic() = shot("traffic", 500) { TrafficScreen(state("connected"), {}, {}) }
}

