package online.blackdemon.app.vpn

/**
 * JNI hev-socks5-tunnel (tun2socks): пакеты из TUN → SOCKS5 Xray.
 * Библиотека libhev-socks5-tunnel.so собирается scripts/build_xray_libs.sh
 * с PKGNAME=online/blackdemon/app/vpn и CLSNAME=TProxy — имена должны совпадать с этим классом.
 */
object TProxy {
    init { System.loadLibrary("hev-socks5-tunnel") }

    @JvmStatic external fun TProxyStartService(configPath: String, fd: Int)
    @JvmStatic external fun TProxyStopService()
    @JvmStatic external fun TProxyGetStats(): LongArray?
}
