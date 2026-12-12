package app.arash.vpn

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private var pending = "DE"
    private val ask = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) go()
    }
    private fun go() = startService(Intent(this, ArashVpnService::class.java).putExtra("cc", pending))
    private fun start(cc: String) { pending = cc; val p = VpnService.prepare(this); if (p == null) go() else ask.launch(p) }
    private fun stop() = startService(Intent(this, ArashVpnService::class.java).setAction("STOP"))

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Surface(Modifier.fillMaxSize()) { Screen() } } }
    }

    @Composable fun Screen() {
        var status by remember { mutableStateOf(State.status) }
        var sel by remember { mutableStateOf(COUNTRIES[0].code) }
        DisposableEffect(Unit) { State.listener = { runOnUiThread { status = State.status } }; onDispose { State.listener = null } }
        Column(Modifier.padding(20.dp).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("ARASH VPN", fontSize = 24.sp)
            Spacer(Modifier.height(32.dp))
            val on = status == "وصل شد"
            Button({ if (on || status.startsWith("در حال")) stop() else start(sel) }, Modifier.size(150.dp)) { Text(if (on) "قطع" else "اتصال") }
            Spacer(Modifier.height(12.dp)); Text(status)
            Spacer(Modifier.height(24.dp))
            COUNTRIES.forEach { c ->
                Row(Modifier.fillMaxWidth().clickable { sel = c.code }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(sel == c.code, { sel = c.code }); val id = resources.getIdentifier("ic_flag_" + c.code.lowercase(), "drawable", packageName)
                    if (id != 0) Image(painterResource(id), "پرچم ${c.name}", Modifier.padding(start = 8.dp).size(36.dp, 24.dp))
                    Text(c.name, Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}
