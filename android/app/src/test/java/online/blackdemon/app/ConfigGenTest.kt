package online.blackdemon.app

import online.blackdemon.app.core.ConfigBuilder
import online.blackdemon.app.core.ConfigHealer
import online.blackdemon.app.core.NodeParser
import online.blackdemon.app.core.RouteMode
import online.blackdemon.app.core.Routing
import online.blackdemon.app.core.SingBoxConfig
import online.blackdemon.app.core.SubLink
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Проверка на реальных форматах ссылок Remnawave 3.4 для нод DE/PL/CA (5 транспортов на ноду).
 * Конфиги пишутся в build/bd-configs — CI прогоняет их через настоящие `xray run -test` и `sing-box check`.
 */
class ConfigGenTest {
    private val links = javaClass.classLoader!!.getResource("remnawave-nodes.txt")!!.readText()
    private val out = File("build/bd-configs").apply { mkdirs() }

    @Test fun parsesAllTransports() {
        val nodes = NodeParser.parseBody(links)
        assertEquals(15, nodes.size)
        assertEquals(setOf("c-DE", "c-PL", "c-CA"), nodes.map { it.group }.toSet())
        nodes.groupBy { it.group }.values.forEach { assertEquals(5, it.size) }
        // XHTTP: extra (xmux, паддинг) доходит до конфига клиента
        val xh = nodes.first { it.transport.contains("xhttp") && it.port == 443 }
        val xs = xh.outbound.getJSONObject("streamSettings").getJSONObject("xhttpSettings")
        assertTrue(xs.has("extra"))
        // Base64-вариант подписки разбирается так же
        val b64 = java.util.Base64.getEncoder().encodeToString(links.toByteArray())
        assertEquals(15, NodeParser.parseBody(b64).size)
    }

    @Test fun buildsFragmentVariant() {
        // обход DPI: вариант с дроблением ClientHello — Xray должен принять конфиг с dialerProxy → frag
        val nodes = NodeParser.parseBody(links)
        val frag = nodes.filter { it.group == "c-DE" }.map { it.copy(transport = it.transport + ConfigBuilder.FRAG) }
        val b = ConfigBuilder(nodes + frag, "c-DE", true, Routing(), geo = true)
        val x = b.build()
        assertTrue(x.contains("\"dialerProxy\":\"frag\""))
        File(out, "xray-frag.json").writeText(x)
        File(out, "singbox-frag.json").writeText(SingBoxConfig(b, File("src/main/assets/geo").absolutePath).build()!!)
    }

    @Test fun buildsConfigsForEveryNetworkProfile() {
        // автонастройка под сеть: Wi-Fi / слабый Wi-Fi / точка доступа / 5G / LTE / 3G — оба ядра принимают конфиг
        val nodes = NodeParser.parseBody(links)
        for (p in online.blackdemon.app.data.NetProfile.entries) {
            val b = ConfigBuilder(nodes, "c-DE", p.tune.mobileLike, Routing(), geo = true, net = p.tune)
            val x = b.build()
            assertTrue(x.contains("\"handshake\":${p.tune.handshake}"))
            File(out, "xray-net-${p.name}.json").writeText(x)
            File(out, "singbox-net-${p.name}.json").writeText(SingBoxConfig(b, File("src/main/assets/geo").absolutePath).build()!!)
            assertTrue(b.tunnelYaml(8500).contains("connect-timeout: ${p.tune.connectTimeout}"))
        }
    }

    @Test fun buildsConfigsForEveryCountryAndMode() {
        val nodes = NodeParser.parseBody(links)
        var n = 0
        for (g in listOf("c-DE", "c-PL", "c-CA")) for (mobile in listOf(true, false)) for (mode in RouteMode.entries) {
            val b = ConfigBuilder(nodes, g, mobile, Routing(mode = mode, directDomains = listOf("example.ru"), proxyDomains = listOf("example.com")), geo = true)
            assertTrue("первым — Reality Vision", b.members().first().transport.endsWith("reality-tcp"))
            val x = b.build()
            JSONObject(x) // валидный JSON
            File(out, "xray-$g-${if (mobile) "mob" else "wifi"}-$mode.json").writeText(x)
            val sb = SingBoxConfig(b, File("src/main/assets/geo").absolutePath).build()
            assertNotNull("sing-box: нет серверов для $g", sb)
            File(out, "singbox-$g-${if (mobile) "mob" else "wifi"}-$mode.json").writeText(sb!!)
            n++
        }
        assertEquals(18, n)
    }

    @Test fun subscriptionLinks() {
        fun id(s: String) = SubLink.parse(s)?.shortId
        fun url(s: String) = SubLink.parse(s)?.url
        assertEquals("AbCdEf123", id("https://sub.layersync.online/AbCdEf123"))
        assertEquals("AbCdEf123", id("AbCdEf123"))
        assertEquals("AbCdEf123", id("https://sub.layersync.online/AbCdEf123/"))
        assertEquals("AbCdEf123", id("https://sub.layersync.online/AbCdEf123?x=1#frag"))
        assertEquals("AbCdEf123", id("http://SUB.layersync.online/AbCdEf123"))
        assertEquals("AbCdEf123", id("sub.layersync.online/AbCdEf123"))
        assertEquals("AbCdEf123", id("Ваша подписка: https://sub.layersync.online/AbCdEf123 — откройте в приложении"))
        assertEquals("AbCdEf123", id("https://sub.layersync.online/api/sub/AbCdEf123"))
        assertEquals("https://sub.layersync.online/api/sub/AbCdEf123", url("https://sub.layersync.online/api/sub/AbCdEf123"))
        assertEquals("AbCdEf123", id("happ://add/https://sub.layersync.online/AbCdEf123"))
        assertEquals("AbCdEf123", id("v2raytun://import/https%3A%2F%2Fsub.layersync.online%2FAbCdEf123"))
        assertEquals("AbCdEf123", id("https://app.blackdemon.online/import/AbCdEf123"))
        assertEquals("AbCdEf123", id("blackdemon://import/AbCdEf123"))
        // сохранённый путь восстанавливается
        assertEquals("https://sub.layersync.online/api/sub/AbCdEf123", url("api/sub/AbCdEf123"))
        // чужие домены — нет
        assertNull(id("https://evil.example/AbCdEf123"))
        assertNull(id("https://sub.layersync.online.evil.example/AbCdEf123"))
    }

    @Test fun healerDropsBrokenServerAndStripsFields() {
        val nodes = NodeParser.parseBody(links)
        val b = ConfigBuilder(nodes, "c-DE", true, Routing(mode = RouteMode.entries.first()), geo = true)
        val x = JSONObject(b.build())
        val outs = x.getJSONArray("outbounds")
        val before = (0 until outs.length()).count { outs.getJSONObject(it).optString("tag").startsWith("out-") }
        // 1) ошибка с тегом — уходит только этот сервер
        val (h1, s1) = ConfigHealer.heal(x.toString(), "infra/conf: failed to build outbound config with tag out-1 > bad", 0)!!
        val o1 = JSONObject(h1).getJSONArray("outbounds")
        assertEquals(before - 1, (0 until o1.length()).count { o1.getJSONObject(it).optString("tag").startsWith("out-") })
        assertEquals(0, s1)
        // 2) ошибка без тега — у серверов остаются только базовые поля
        val (h2, _) = ConfigHealer.heal(x.toString(), "infra/conf/serial: failed to parse json config > infra/conf: unknown", 0)!!
        assertTrue(!h2.contains("\"extra\""))
        File(out, "xray-healed.json").writeText(h2)
    }
}
