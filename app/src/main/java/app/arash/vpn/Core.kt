package app.arash.vpn

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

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
    fun aetherDir(ctx: Context): File = ensure(ctx, "aether")
    fun xrayDir(ctx: Context): File = ensure(ctx, "xray")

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
        val cmd = listOf(File(dir, "aether").absolutePath, "--h3", "--handshake-via", code,
            "--bind", "127.0.0.1:$SOCKS_PORT", "--config", cfg.absolutePath)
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

    /** Tries the links of one custom country in order. Leaves the working one running. */
    fun startCustom(ctx: Context, code: String, waitMs: Long): Boolean {
        Remote.refresh(ctx)
        for (l in Remote.links(ctx, code)) {
            try { startXray(ctx, l); if (waitReady(waitMs) && Probe.ping() > 0) return true } catch (_: Throwable) {}
            stop()
        }
        return false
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
    const val LIMIT_MS = 5_000L           // a country that has not answered by then is marked failed
    private const val BASE_PORT = 18190   // probes run on their own ports, away from the real tunnel (1819)

    /** Round-trip time in ms through a SOCKS5 port, or -1. */
    fun pingOn(port: Int, timeoutMs: Int = 4000): Int = try {
        val t = System.nanoTime()
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
        val c = URL("https://cp.cloudflare.com/generate_204").openConnection(proxy) as HttpURLConnection
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
        c.responseCode
        c.disconnect()
        ((System.nanoTime() - t) / 1_000_000).toInt()
    } catch (_: Exception) { -1 }

    /** Ping of the running real tunnel: best of two tries, or -1. */
    fun ping(): Int {
        var best = -1
        repeat(2) {
            val ms = pingOn(SOCKS_PORT, 7000)
            if (ms > 0 && (best < 0 || ms < best)) best = ms
        }
        return best
    }

    /** Starts a throw-away core with [launch], pings as soon as its port answers, kills it. -1 if it never works. */
    private fun runAndPing(procs: MutableList<Process>, port: Int, end: Long, launch: () -> Process): Int {
        val p = try { launch() } catch (_: Throwable) { return -1 }
        synchronized(procs) { procs.add(p) }
        try {
            while (System.currentTimeMillis() < end && p.isAlive) {
                val up = try { Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 300) }; true } catch (_: Exception) { false }
                if (up) {
                    val left = (end - System.currentTimeMillis()).toInt()
                    if (left < 300) break
                    val ms = pingOn(port, left)   // Aether holds the connection until its tunnel is up
                    if (ms > 0) return ms
                }
                Thread.sleep(150)
            }
            return -1
        } finally { p.destroyForcibly() }
    }

    private fun launchAether(ctx: Context, code: String, port: Int, slot: Int): Process {
        val d = Core.aetherDir(ctx)
        val cfg = File(ctx.filesDir, "aether-config-p$slot").apply { mkdirs() }
        return ProcessBuilder(File(d, "aether").absolutePath, "--h3", "--handshake-via", code,
            "--bind", "127.0.0.1:$port", "--config", cfg.absolutePath)
            .directory(d).redirectErrorStream(true).redirectOutput(File(ctx.filesDir, "probe-$slot.log")).start()
    }

    private fun launchXray(ctx: Context, link: String, port: Int, slot: Int): Process {
        val d = Core.xrayDir(ctx)
        val cfg = File(d, "probe-$slot.json"); cfg.writeText(Vless.toXray(link, port))
        val pb = ProcessBuilder(File(d, "xray").absolutePath, "run", "-c", cfg.absolutePath)
            .directory(d).redirectErrorStream(true).redirectOutput(File(ctx.filesDir, "probe-$slot.log"))
        pb.environment()["XRAY_LOCATION_ASSET"] = d.absolutePath
        return pb.start()
    }

    /** Tests every country at the same time and returns the one with the lowest ping, or null. */
    fun all(ctx: Context): String? {
        VpnState.probing = true
        val procs = mutableListOf<Process>()
        try {
            Core.prepare(ctx)
            if (BuiltIn.CUSTOM.isNotEmpty()) Core.xrayDir(ctx)
            val total = COUNTRIES.size
            VpnState.note = "تست پینگ…"
            val refreshed = lazy { try { Remote.refresh(ctx) } catch (_: Throwable) { false } }
            val done = AtomicInteger(0)
            val deadline = System.currentTimeMillis() + LIMIT_MS   // the whole test never takes longer than this
            val pool = Executors.newFixedThreadPool(minOf(total, 6).coerceAtLeast(1))
            val jobs = COUNTRIES.mapIndexed { i, c ->
                pool.submit(Runnable {
                    val port = BASE_PORT + i
                    var ms = -1
                    var skip = false
                    try {
                        if (isCustom(c.code)) {
                            refreshed.value
                            val links = Remote.links(ctx, c.code)
                            if (links.isEmpty()) skip = true
                            for (l in links) {
                                ms = runAndPing(procs, port, deadline) { launchXray(ctx, l, port, i) }
                                if (ms > 0) break
                            }
                        } else {
                            ms = runAndPing(procs, port, deadline) { launchAether(ctx, c.code, port, i) }
                        }
                    } catch (_: Throwable) {}
                    if (!skip) VpnState.results[c.code] = ms
                    VpnState.note = "تست پینگ (" + fa(done.incrementAndGet()) + "/" + fa(total) + ")"
                })
            }
            jobs.forEach { try { it.get(LIMIT_MS + 1_500, TimeUnit.MILLISECONDS) } catch (_: Exception) {} }
            pool.shutdown()
            val best = VpnState.results.filter { it.value > 0 }.minByOrNull { it.value }?.key
            VpnState.bestCode = best; VpnState.bestAt = System.currentTimeMillis()
            return best
        } finally {
            synchronized(procs) { procs.forEach { it.destroyForcibly() } }
            VpnState.probing = false; VpnState.note = ""
        }
    }
}

fun fa(n: Int): String = n.toString().map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")
