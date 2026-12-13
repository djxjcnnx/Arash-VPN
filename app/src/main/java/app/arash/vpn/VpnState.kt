package app.arash.vpn

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Shared state the service writes and the screen reads. stage: 0 off, 1..3 connecting, 4 connected. */
object VpnState {
    var stage by mutableStateOf(0)
    var code by mutableStateOf("")
    var pingMs by mutableStateOf(-1)
    var connectedIn by mutableStateOf(0)
    var error by mutableStateOf("")
    var note by mutableStateOf("")
    var probing by mutableStateOf(false)
    var poster by mutableStateOf(false)
    val results = mutableStateMapOf<String, Int>()
    var bestCode: String? = null
    var bestAt = 0L
    private var t0 = 0L

    fun begin() { t0 = System.currentTimeMillis(); error = ""; note = ""; pingMs = -1; poster = false; stage = 1 }
    fun done() { connectedIn = ((System.currentTimeMillis() - t0) / 1000).toInt(); stage = 4; poster = true }
    fun fail(msg: String) { error = msg; stage = 0; note = ""; poster = false }
}
