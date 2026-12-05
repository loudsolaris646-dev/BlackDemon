package online.blackdemon.app

import online.blackdemon.app.core.LocalProxy
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** Вход в локальный SOCKS по логину/паролю: клиент приложения проходит, имя хоста уходит в ядро. */
class LocalProxyTest {
    @Test fun authenticatesAndConnectsByName() {
        val srv = ServerSocket(LocalProxy.port, 1, InetAddress.getByName("127.0.0.1"))
        var seenHost = ""
        var authOk = false
        val t = thread {
            srv.accept().use { s ->
                val i = DataInputStream(s.getInputStream()); val o = s.getOutputStream()
                i.readByte(); val n = i.readByte().toInt(); val methods = ByteArray(n).also { i.readFully(it) }
                check(2.toByte() in methods)
                o.write(byteArrayOf(5, 2))
                i.readByte()
                val u = String(ByteArray(i.readUnsignedByte()).also { i.readFully(it) })
                val p = String(ByteArray(i.readUnsignedByte()).also { i.readFully(it) })
                authOk = u == LocalProxy.user && p == LocalProxy.pass
                o.write(byteArrayOf(1, if (authOk) 0 else 1))
                i.readByte(); i.readByte(); i.readByte(); check(i.readByte().toInt() == 3)
                seenHost = String(ByteArray(i.readUnsignedByte()).also { i.readFully(it) }); i.readUnsignedShort()
                o.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0))
                val req = StringBuilder()
                while (!req.endsWith("\r\n\r\n")) req.append(i.read().toChar())
                o.write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n".toByteArray()); o.flush()
            }
        }
        val code = LocalProxy.client(5_000).newCall(okhttp3.Request.Builder().url("http://probe.example/gen").build())
            .execute().use { it.code }
        t.join(5_000); srv.close()
        assertEquals(true, authOk)
        assertEquals("probe.example", seenHost)
        assertEquals(204, code)
    }
}
