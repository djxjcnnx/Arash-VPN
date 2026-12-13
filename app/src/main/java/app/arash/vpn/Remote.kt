package app.arash.vpn

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * Turkey servers come from servers.json in the project's GitHub repo, so one edit updates every user.
 * File format: {"tr": ["vless://...", "vless://..."]}
 */
object Remote {
    private val URLS = listOf(
        "https://raw.githubusercontent.com/djxjcnnx/Arash-VPN/main/servers.json",
        "https://cdn.jsdelivr.net/gh/djxjcnnx/Arash-VPN@main/servers.json",
    )
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("arash", 0)
    private fun clean(l: List<String>) = l.map { it.trim() }.filter { it.startsWith("vless://") }.distinct()

    /** Links for one custom country: the last downloaded ones first, then the ones built into the app. */
    fun links(ctx: Context, code: String): List<String> {
        val saved = (prefs(ctx).getString("links_$code", "") ?: "").split("\n")
        return clean(saved + (BuiltIn.CUSTOM.firstOrNull { it.code == code }?.links ?: emptyList()))
    }

    /** Downloads servers.json ({"TR": [...], "AE": [...]}); returns true if something was saved. */
    fun refresh(ctx: Context): Boolean {
        for (u in URLS) {
            try {
                val c = URL(u).openConnection() as HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 6000
                if (c.responseCode != 200) { c.disconnect(); continue }
                val body = c.inputStream.bufferedReader().use { it.readText() }
                c.disconnect()
                val json = JSONObject(body)
                var saved = false
                for (cu in BuiltIn.CUSTOM) {
                    val arr = json.optJSONArray(cu.code) ?: json.optJSONArray(cu.code.lowercase()) ?: continue
                    val list = clean((0 until arr.length()).map { arr.getString(it) })
                    if (list.isNotEmpty()) { prefs(ctx).edit().putString("links_" + cu.code, list.joinToString("\n")).apply(); saved = true }
                }
                if (saved) return true
            } catch (_: Exception) {}
        }
        return false
    }
}

/** Turns a vless:// link into an Xray config with a local SOCKS5 inbound. */
object Vless {
    fun toXray(link: String, port: Int): String {
        val raw = link.trim().substringBefore('#')
        require(raw.startsWith("vless://")) { "لینک باید با vless:// شروع بشه" }
        val u = java.net.URI(raw)
        val id = u.userInfo ?: error("uuid پیدا نشد")
        val host = u.host ?: error("آدرس سرور پیدا نشد")
        val p = if (u.port > 0) u.port else 443
        val q = HashMap<String, String>()
        (u.rawQuery ?: "").split("&").filter { it.contains("=") }.forEach {
            val kv = it.split("=", limit = 2); q[kv[0]] = URLDecoder.decode(kv[1], "UTF-8")
        }
        val net = q["type"] ?: "tcp"
        val netName = if (net == "splithttp") "xhttp" else net
        val sec = q["security"] ?: "none"
        val ss = JSONObject().put("network", netName).put("security", sec)
        if (sec == "tls") {
            val t = JSONObject().put("serverName", q["sni"] ?: q["host"] ?: host).put("fingerprint", q["fp"] ?: "chrome")
            q["alpn"]?.let { t.put("alpn", JSONArray(it.split(","))) }
            ss.put("tlsSettings", t)
        }
        if (sec == "reality") {
            ss.put("realitySettings", JSONObject().put("serverName", q["sni"] ?: host).put("fingerprint", q["fp"] ?: "chrome")
                .put("publicKey", q["pbk"] ?: "").put("shortId", q["sid"] ?: "").put("spiderX", q["spx"] ?: ""))
        }
        when {
            net == "ws" -> ss.put("wsSettings", JSONObject().put("path", q["path"] ?: "/").put("headers", JSONObject().put("Host", q["host"] ?: host)))
            net == "grpc" -> ss.put("grpcSettings", JSONObject().put("serviceName", q["serviceName"] ?: "").put("multiMode", q["mode"] == "multi"))
            netName == "xhttp" -> ss.put("xhttpSettings", JSONObject().put("path", q["path"] ?: "/").put("host", q["host"] ?: host).put("mode", q["mode"] ?: "auto"))
            net == "httpupgrade" -> ss.put("httpupgradeSettings", JSONObject().put("path", q["path"] ?: "/").put("host", q["host"] ?: host))
        }
        ss.put("sockopt", JSONObject().put("domainStrategy", "UseIP"))
        val user = JSONObject().put("id", id).put("encryption", q["encryption"] ?: "none")
        q["flow"]?.takeIf { it.isNotEmpty() }?.let { user.put("flow", it) }
        val out = JSONObject().put("protocol", "vless").put("tag", "proxy")
            .put("settings", JSONObject().put("vnext", JSONArray().put(JSONObject().put("address", host).put("port", p).put("users", JSONArray().put(user)))))
            .put("streamSettings", ss)
        val inb = JSONObject().put("listen", "127.0.0.1").put("port", port).put("protocol", "socks")
            .put("settings", JSONObject().put("auth", "noauth").put("udp", true).put("ip", "127.0.0.1"))
        return JSONObject().put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", JSONObject().put("servers", JSONArray().put("1.1.1.1").put("8.8.8.8")))
            .put("inbounds", JSONArray().put(inb)).put("outbounds", JSONArray().put(out)).toString()
    }
}
