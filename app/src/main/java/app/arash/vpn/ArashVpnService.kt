package app.arash.vpn

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import kotlin.concurrent.thread

object State { @Volatile var status = "قطع"; @Volatile var listener: (() -> Unit)? = null
    fun set(s: String) { status = s; listener?.invoke() } }

class ArashVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == "STOP") { shutdown(); return START_NOT_STICKY }
        val code = i?.getStringExtra("cc") ?: "DE"
        thread {
            State.set("در حال اتصال...")
            try {
                Core.start(this, code)
                if (!Core.waitReady()) { val t = Core.tail(); shutdown(); State.set("اتصال نشد. " + t); return@thread }
                tun = Builder().setSession("ARASH VPN").setMtu(1500)
                    .addAddress("10.8.0.2", 32).addRoute("0.0.0.0", 0).addDnsServer("1.1.1.1")
                    .addDisallowedApplication(packageName) // keep the core's own traffic out of the tunnel
                    .establish()
                Tun2Socks.start(tun!!.fd, filesDir.absolutePath)
                State.set("وصل شد")
            } catch (e: Throwable) { State.set("خطا: " + (e.message ?: e.javaClass.simpleName)); shutdown() }
        }
        return START_STICKY
    }

    private fun shutdown() {
        Tun2Socks.stop(); Core.stop(); tun?.close(); tun = null
        State.set("قطع"); stopSelf()
    }
    override fun onDestroy() { shutdown() }
}
