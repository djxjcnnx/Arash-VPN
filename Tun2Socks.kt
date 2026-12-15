package app.arash.vpn

import hev.htproxy.TProxyService
import java.io.File

/** TUN -> SOCKS5 127.0.0.1:1819 using hev-socks5-tunnel (prebuilt AAR). DNS is answered by hev (mapdns), so no UDP is needed. */
object Tun2Socks {
    const val DNS = "198.18.0.2"

    fun start(tunFd: Int, filesDir: String) {
        val cfg = File(filesDir, "hev.yml")
        cfg.writeText(
            """
            tunnel:
              mtu: 1500
            socks5:
              port: $SOCKS_PORT
              address: 127.0.0.1
              udp: 'udp'
            mapdns:
              address: $DNS
              port: 53
              network: 100.64.0.0
              netmask: 255.192.0.0
              cache-size: 10000
            misc:
              log-level: warn
            """.trimIndent()
        )
        TProxyService.TProxyStartService(cfg.absolutePath, tunFd)
    }
    fun stop() { try { TProxyService.TProxyStopService() } catch (_: Throwable) {} }
}
