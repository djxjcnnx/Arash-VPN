package app.arash.vpn

import hev.htproxy.TProxyService
import java.io.File

/** TUN -> SOCKS5 127.0.0.1:1819 using hev-socks5-tunnel (prebuilt AAR). */
object Tun2Socks {
    fun start(tunFd: Int, filesDir: String) {
        val cfg = File(filesDir, "hev.yml")
        cfg.writeText("""
            tunnel:
              mtu: 1500
            socks5:
              port: $SOCKS_PORT
              address: 127.0.0.1
              udp: 'udp'
            misc:
              log-level: warn
        """.trimIndent())
        TProxyService.TProxyStartService(cfg.absolutePath, tunFd)
    }
    fun stop() { try { TProxyService.TProxyStopService() } catch (_: Throwable) {} }
}
