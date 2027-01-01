package online.layersync.blackdemon

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import online.layersync.blackdemon.data.Server
import online.layersync.blackdemon.vpn.Net
import online.layersync.blackdemon.vpn.Route
import online.layersync.blackdemon.vpn.RoutePolicy
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoutePolicyTest {
    private fun s(name: String, net: String, port: Int) = Server(name, "$port.example", port, "vless://u@$port.example:$port?type=$net#$name")
    private val list = listOf(s("Германия", "raw", 1), s("Германия", "xhttp", 2), s("Канада", "raw", 3), s("Канада", "xhttp", 4))
    private val beeline = Net(1, true, "25099", setOf("10.0.0.1"))
    private val wifi = Net(2, false, "", setOf("192.168.0.2"))
    private fun ports(r: List<Route>) = r.map { it.server.port }

    @Test fun beelineStartsWithXhttp() {
        val r = RoutePolicy.order(list, beeline, "", "", emptySet())
        assertTrue(beeline.beeline)
        assertEquals(listOf(2, 4, 2, 4, 1, 3), ports(r))
        assertTrue(r[2].packetUp)
    }
    @Test fun wifiStartsWithTcp() = assertEquals(listOf(1, 3, 2, 4), ports(RoutePolicy.order(list, wifi, "", "", emptySet())))
    @Test fun rememberedGoesFirst() = assertEquals(3, RoutePolicy.order(list, beeline, "", Route(list[2]).id, emptySet()).first().server.port)
    @Test fun failedGoesLastButStays() {
        val r = RoutePolicy.order(list, beeline, "", Route(list[1]).id, setOf(Route(list[1]).id))
        assertEquals(4, r.first().server.port); assertEquals(2, r.last().server.port); assertEquals(6, r.size)
    }
    @Test fun chosenCountryFirstOthersAreBackup() = assertEquals(listOf(4, 4, 3, 2, 2, 1), ports(RoutePolicy.order(list, beeline, "Канада", "", emptySet())))
    @Test fun memoryIsPerOperator() { assertNotEquals(beeline.key, Net(1, true, "25001", emptySet()).key); assertEquals("wifi", wifi.key) }

    @Test fun deadFirstServerCostsOnlyStagger() = runTest {
        val routes = list.map { Route(it) }
        val won = RoutePolicy.race(this, routes, 2_500, 25_000) { r -> if (r.server.port == 1) { delay(12_000); -1 } else { delay(300); 300 } }
        assertEquals(2, won?.server?.port); assertEquals(2_800L, currentTime)
    }
    @Test fun quickFailureMovesOnAtOnce() = runTest {
        val won = RoutePolicy.race(this, list.map { Route(it) }, 2_500, 25_000) { r -> delay(50); if (r.server.port < 4) error("refused") else 50 }
        assertEquals(4, won?.server?.port); assertTrue(currentTime < 1_000)
    }
    @Test fun allDeadReturnsNull() = runTest { assertNull(RoutePolicy.race(this, list.map { Route(it) }, 2_500, 25_000) { -1 }) }
    @Test fun hungProbesStopAtTimeout() = runTest {
        val gate = CompletableDeferred<Long>()
        val won = RoutePolicy.race(this, list.map { Route(it) }, 2_500, 25_000) { gate.await() }
        assertNull(won); assertEquals(25_000L, currentTime); gate.complete(-1)
    }
    @Test fun backoffIsCapped() { assertEquals(2_000, RoutePolicy.backoff(0)); assertEquals(30_000, RoutePolicy.backoff(99)) }
}
