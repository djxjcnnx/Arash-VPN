package app.arash.vpn

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import java.util.concurrent.TimeUnit

/** Exit countries. Psiphon starts in this region, Aether keeps the exit there (--handshake-via). */
data class Country(val code: String, val name: String)
val COUNTRIES: List<Country> = BuiltIn.CUSTOM.map { Country(it.code, it.name) } + listOf(
    Country("DE", "آلمان"), Country("FR", "فرانسه"), Country("NL", "هلند"),
    Country("GB", "بریتانیا"), Country("SE", "سوئد"), Country("FI", "فنلاند"),
)
fun isCustom(code: String) = BuiltIn.CUSTOM.any { it.code == code }
fun nameOf(code: String) = COUNTRIES.firstOrNull { it.code == code }?.name ?: code
const val SOCKS_PORT = 1819

object Core {
    private var proc: Process? = null
    private lateinit var dir: File
    private lateinit var log: File

    /** Copies a bundled core (assets/<name>) to app storage once and marks the programs executable. */
    private fun ensure(ctx: Context, name: String): File {
        val d = File(ctx.filesDir, name); log = File(ctx.filesDir, "core.log")
        val mark = File(d, ".ok-v2")
        if (!mark.exists()) { d.deleteRecursively(); copy(ctx, name, d); mark.writeText("1") }
        File(d, name).setExecutable(true, false)
        File(d, "pt").listFiles()?.forEach { it.setExecutable(true, false) }
        return d
    }
    fun prepare(ctx: Context) { dir = ensure(ctx, "aether") }

    private fun copy(ctx: Context, asset: String, to: File) {
        val kids = ctx.assets.list(asset)
        if (kids.isNullOrEmpty()) {
            to.parentFile?.mkdirs()
            ctx.assets.open(asset).use { i -> to.outputStream().use { o -> i.copyTo(o) } }
        } else { to.mkdirs(); kids.forEach { copy(ctx, "$asset/$it", File(to, it)) } }
    }

    /** Flags are from Aether's docs: HTTP/3, handshake through Psiphon in <code>, SOCKS5 on 127.0.0.1:1819. */
    fun start(ctx: Context, code: String) {
        stop(); prepare(ctx)
        val cfg = File(ctx.filesDir, "aether-config").apply { mkdirs() }
        // Psiphon only, through a CDN (fronted meek), exit in <code>. No WARP scan needed.
        val cmd = listOf(File(dir, "aether").absolutePath, "--psiphon-only",
            "--psiphon-region", code, "--psiphon-mode", "cdn",
            "--bind", "127.0.0.1:$SOCKS_PORT")
        log.writeText("")
        proc = ProcessBuilder(cmd).directory(dir).redirectErrorStream(true).redirectOutput(log).start()
    }

    /** Runs Xray with one vless:// link (SOCKS5 on 127.0.0.1:1819). */
    fun startXray(ctx: Context, link: String) {
        stop()
        val d = ensure(ctx, "xray")
        val cfg = File(d, "config.json"); cfg.writeText(Vless.toXray(link, SOCKS_PORT))
        log.writeText("")
        val pb = ProcessBuilder(File(d, "xray").absolutePath, "run", "-c", cfg.absolutePath)
            .directory(d).redirectErrorStream(true).redirectOutput(log)
        pb.environment()["XRAY_LOCATION_ASSET"] = d.absolutePath
        proc = pb.start()
    }

    @Volatile var lastError = ""

    /** Tries the links of one custom country in order. Leaves the working one running. */
    fun startCustom(ctx: Context, code: String, waitMs: Long): Boolean {
        Remote.refresh(ctx)
        val links = Remote.links(ctx, code)
        if (links.isEmpty()) { lastError = "هیچ لینکی ثبت نشده"; return false }
        for (l in links) {
            try {
                startXray(ctx, l)
                if (waitReady(waitMs)) {
                    if (Probe.ping() > 0) return true
                    lastError = "xray بالا اومد ولی ترافیک رد نشد (سرور بلاک یا خراب)"
                } else lastError = "xray بالا نیومد: " + tail()
            } catch (e: Throwable) { lastError = e.message ?: e.javaClass.simpleName }
            stop()
        }
        return false
    }

    /** Aether opens its SOCKS port at once but may still be scanning for a gateway. Wait until real traffic passes; returns ping ms or -1. */
    fun waitTraffic(timeoutMs: Long): Int {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end && alive()) {
            val ms = Probe.ping()
            if (ms > 0) return ms
            VpnState.note = "در حال پیدا کردن مسیر…"
            Thread.sleep(1000)
        }
        return -1
    }

    fun alive() = proc?.isAlive == true
    fun stop() {
        proc?.let { p ->
            p.destroy()
            try { if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly() } catch (_: Exception) {}
        }
        proc = null
    }
    fun tail(): String = try { log.readLines().takeLast(3).joinToString(" ").take(160) } catch (_: Throwable) { "" }

    /** Waits until the local SOCKS5 port accepts connections. */
    fun waitReady(timeoutMs: Long = 90_000): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end && alive()) {
            try { Socket().use { it.connect(InetSocketAddress("127.0.0.1", SOCKS_PORT), 400) }; return true }
            catch (_: Exception) { Thread.sleep(500) }
        }
        return false
    }
}

object Probe {
    /** Round-trip time in ms through the running core, or -1. */
    fun ping(): Int {
        var best = -1
        repeat(2) {
            try {
                val t = System.nanoTime()
                val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", SOCKS_PORT))
                val c = URL("https://cp.cloudflare.com/generate_204").openConnection(proxy) as HttpURLConnection
                c.connectTimeout = 7000; c.readTimeout = 7000
                c.responseCode
                c.disconnect()
                val ms = ((System.nanoTime() - t) / 1_000_000).toInt()
                if (best < 0 || ms < best) best = ms
            } catch (_: Exception) {}
        }
        return best
    }

    /** Tests every country one by one and returns the one with the lowest ping, or null. */
    fun all(ctx: Context): String? {
        VpnState.probing = true
        try {
            COUNTRIES.forEachIndexed { i, c ->
                VpnState.note = "تست " + nameOf(c.code) + " (" + fa(i + 1) + "/" + fa(COUNTRIES.size) + ")"
                var ms = -1
                if (isCustom(c.code) && Remote.links(ctx, c.code).isEmpty()) return@forEachIndexed
                try {
                    if (isCustom(c.code)) { if (Core.startCustom(ctx, c.code, 12_000)) ms = ping() }
                    else { Core.start(ctx, c.code); if (Core.waitReady(15_000)) ms = Core.waitTraffic(30_000) }
                } catch (_: Throwable) {}
                Core.stop()
                VpnState.results[c.code] = ms
            }
            val best = VpnState.results.filter { it.value > 0 }.minByOrNull { it.value }?.key
            VpnState.bestCode = best; VpnState.bestAt = System.currentTimeMillis()
            return best
        } finally { VpnState.probing = false; VpnState.note = "" }
    }
}

fun fa(n: Int): String = n.toString().map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")
