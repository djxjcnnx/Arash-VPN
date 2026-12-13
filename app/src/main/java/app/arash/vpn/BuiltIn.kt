package app.arash.vpn

/** A country served by your own server(s). code = two letters (TR, AE, US...), links = vless:// links. */
data class Custom(val code: String, val name: String, val links: List<String>)

/**
 * Your own servers, built into the app. To add a country, copy one Custom(...) block, change the code,
 * the Persian name and the links. The flag is picked from the code automatically.
 * The same codes can also be updated without a new APK through servers.json (see README).
 */
object BuiltIn {
    val CUSTOM: List<Custom> = listOf(
        Custom("TR", "ترکیه", listOf(
            // "vless://PASTE-YOUR-LINK-HERE",
        )),
        // Custom("AE", "امارات", listOf(
        //     "vless://...",
        // )),
    )
}
