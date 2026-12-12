package app.arash.vpn

import android.content.Context
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/** Exit countries. Psiphon starts in this region, Aether keeps the exit there (--handshake-via). */
data class Country(val code: String, val flag: String, val name: String)
val COUNTRIES = listOf(
    Country("DE", "🇩🇪", "آلمان"), Country("FR", "🇫🇷", "فرانسه"), Country("NL", "🇳🇱", "هلند"),
    Country("GB", "🇬🇧", "بریتانیا"), Country("SE", "🇸🇪", "سوئد"), Country("TR", "🇹🇷", "ترکیه"),
)
const val SOCKS_PORT = 1819

object Core {
    private var proc: Process? = null
    private lateinit var dir: File
    private lateinit var log: File

    /** Copies Aether (and its pt/ helpers) from assets to app storage and marks them executable. */
    fun prepare(ctx: Context) {
        dir = File(ctx.filesDir, "aether"); log = File(ctx.filesDir, "core.log")
        val mark = File(dir, ".ok")
        if (!mark.exists()) { dir.deleteRecursively(); copy(ctx, "aether", dir); mark.writeText("1") }
        File(dir, "aether").setExecutable(true, false)
        File(dir, "pt").listFiles()?.forEach { it.setExecutable(true, false) }
    }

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

    fun alive() = proc?.isAlive == true
    fun stop() { proc?.destroy(); proc = null }
    fun tail(): String = try { log.readLines().takeLast(3).joinToString(" ").take(160) } catch (_: Exception) { "" }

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
