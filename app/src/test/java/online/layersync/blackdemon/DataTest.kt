package online.layersync.blackdemon

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import online.layersync.blackdemon.data.*
import online.layersync.blackdemon.vpn.XrayConfig
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as Robo
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Robo(sdk = [34])
class DataTest {
    private val tok = "0123456789abcdef0123456789abcdef"
    private val want = "https://sub.layersync.online/sub/$tok"

    @Test fun acceptsEveryOwnLinkForm() {
        listOf(want, "https://sub.layersync.online/$tok", tok, "blackdemon://add?url=https%3A%2F%2Fsub.layersync.online%2Fsub%2F$tok",
            "blackdemon://import/https%3A%2F%2Fsub.layersync.online%2F$tok", "  $want/ ").forEach { assertEquals(it, want, SubLink.normalize(it)) }
    }
    @Test fun rejectsForeignLinks() {
        listOf("https://evil.example/sub/$tok", "http://sub.layersync.online/sub/$tok", "https://sub.layersync.online.evil.example/sub/$tok",
            "https://sub.layersync.online@evil.example/sub/$tok", "blackdemon://add?url=https%3A%2F%2Fevil.example%2Fsub%2F$tok",
            "https://sub.layersync.online/sub/../$tok", "blackdemon://open", "").forEach { assertNull(it, SubLink.normalize(it)) }
    }
    @Test fun keepsSubscriptionAndDeviceFrom28() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("blackdemon_prefs", 0).edit().putString("active_sub_url", want).putString("device_id", "old-device").commit()
        val s = Store(ctx)
        assertEquals(want, s.subUrl); assertEquals("old-device", s.deviceId); assertEquals(tok, s.token)
        s.clearAccount(); assertEquals("", s.subUrl); assertEquals("old-device", s.deviceId)
    }
    @Test fun parsesPanelAnswers() {
        val a = Parse.account("""{"plan":null,"status":"ACTIVE","expire_at":1799000000,"used_bytes":5,"total_bytes":0,"device_limit":null,"devices":[{"hwid":"h","model":"m","os":"Android","id":1,"last":2}],"bound":true,"balance":299,"days_left":11,"autorenew":false,"referrals":{"invited":1,"paid":0,"earned":0}}""")!!
        assertEquals("", a.plan); assertEquals(0, a.deviceLimit); assertEquals(1, a.devices.size); assertTrue(a.telegram)
        assertNull(Parse.account("<html>")); assertTrue(Parse.news("").isEmpty())
        assertEquals("", Parse.news("""{"items":[{"id":1,"title":"t","text":"x","url":"javascript:alert(1)","ts":1,"pinned":false}]}""")[0].url)
        assertEquals(280500, Parse.release("""{"versionCode":280500,"versionName":"28.5.0","apkUrl":"https://a/b.apk","sha256":"AB"}""")!!.code)
    }
    @Test fun formats() { assertEquals("1 день", days(1)); assertEquals("12 дней", days(12)); assertEquals("23 дня", days(23)); assertEquals("1 299 ₽", rub(1299)); assertEquals("Канада", placeOf("BlackDemon-Канада").title) }

    /** Пишет конфиги в build/configs: CI и разработчик проверяют их настоящим ядром командой xray run -test. */
    @Test fun buildsConfigs() {
        val q = "encryption=none&security=reality&sni=de.example.com&fp=chrome&pbk=${Base64.encodeToString(ByteArray(32) { (it * 7 + 3).toByte() }, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)}&sid=ab12&spx=%2F"
        val u = "vless://11111111-2222-4333-8444-555555555555@de.example.com"
        val body = listOf("$u:443?type=raw&$q#Германия", "$u:8443?type=xhttp&path=%2Fx&mode=auto&$q#Германия", "$u:2053?type=grpc&serviceName=g&$q#Канада",
            "trojan://pass@de.example.com:443?type=ws&path=%2Fw&$q".replace("security=reality", "security=tls") + "#Польша").joinToString("\n")
        val servers = Servers.parse(Base64.encodeToString(body.toByteArray(), Base64.DEFAULT))
        assertEquals(listOf("raw", "xhttp", "grpc", "ws"), servers.map { it.network })
        val dir = File("build/configs").apply { deleteRecursively(); mkdirs() }
        servers.forEach { s -> for (cell in listOf(true, false)) for (ru in listOf(true, false)) for (up in listOf(false, true)) {
            if (up && s.network != "xhttp") continue
            val c = XrayConfig.build(s.link, "203.0.113.7", cell, ru, up); File(dir, "${s.network}-$cell-$ru-$up.json").writeText(c)
            val out = JSONObject(c).getJSONArray("outbounds").getJSONObject(0)
            assertEquals("203.0.113.7", out.getJSONObject("settings").getString("address"))
            assertEquals("de.example.com", out.getJSONObject("streamSettings").getJSONObject(if (s.network == "ws") "tlsSettings" else "realitySettings").getString("serverName"))
            assertEquals(if (cell) 20 else 45, out.getJSONObject("streamSettings").getJSONObject("sockopt").getInt("tcpKeepAliveIdle"))
        } }
    }
}
