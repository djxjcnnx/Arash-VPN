package app.arash.vpn

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import kotlin.concurrent.thread

class ArashVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    @Volatile private var gen = 0

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == "STOP") { shutdown(); stopSelf(); return START_NOT_STICKY }
        val want = i?.getStringExtra("cc") ?: "AUTO"
        val my = ++gen
        thread { connect(want, my) }
        return START_NOT_STICKY
    }

    private fun cleanup() {
        Tun2Socks.stop(); Core.stop()
        try { tun?.close() } catch (_: Exception) {}
        tun = null
    }

    private fun connect(want: String, my: Int) {
        cleanup(); VpnState.begin()
        try {
            Core.prepare(this)
            VpnState.stage = 2
            val code = if (want == "AUTO") {
                val cached = VpnState.bestCode?.takeIf { System.currentTimeMillis() - VpnState.bestAt < 20 * 60_000 }
                cached ?: Probe.all(this) ?: throw IllegalStateException("هیچ سروری جواب نداد")
            } else want
            if (my != gen) return
            VpnState.code = code; VpnState.note = "سرور: " + nameOf(code)
            if (isCustom(code)) {
                if (!Core.startCustom(this, code, 20_000)) throw IllegalStateException("سرور " + nameOf(code) + ": " + Core.lastError)
            } else {
                Core.start(this, code)
                if (!Core.waitReady()) throw IllegalStateException("اتصال نشد. " + Core.tail())
            }
            if (my != gen) return
            val ms = Core.waitTraffic(if (isCustom(code)) 15_000 else 120_000)
            if (ms <= 0) throw IllegalStateException("وصل شد ولی ترافیک رد نمی‌شه. " + Core.tail())
            VpnState.pingMs = ms
            VpnState.stage = 3
            tun = Builder().setSession("ARASH VPN").setMtu(1500)
                .addAddress("10.8.0.2", 32).addRoute("0.0.0.0", 0).addDnsServer(Tun2Socks.DNS)
                .addDisallowedApplication(packageName) // keep the core's own traffic out of the tunnel
                .establish() ?: throw IllegalStateException("اجازه‌ی VPN داده نشد")
            Tun2Socks.start(tun!!.fd, filesDir.absolutePath)
            VpnState.done()
        } catch (e: Throwable) {
            cleanup()
            VpnState.fail(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun shutdown() { gen++; cleanup(); VpnState.stage = 0; VpnState.poster = false }
    override fun onDestroy() { shutdown() }
}
