package app.arash.vpn

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.concurrent.thread

private val BG1 = Color(0xFF050A17)
private val BG2 = Color(0xFF10224A)
private val TQ = Color(0xFF2FE0CC)
private val GOLD = Color(0xFFF2C46B)
private val INK = Color(0xFFF0F5FF)
private val MUTE = Color(0xFF93A7C6)
private val CARD = Color(0x14FFFFFF)
private val LINE = Color(0x24FFFFFF)
private val BAD = Color(0xFFFF9966)

class MainActivity : ComponentActivity() {
    private var pending = "AUTO"
    private val ask = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) go()
    }
    private fun go() { startService(Intent(this, ArashVpnService::class.java).putExtra("cc", pending)) }
    private fun start(cc: String) {
        pending = cc; VpnState.error = ""; VpnState.stage = 1
        val p = VpnService.prepare(this)
        if (p == null) go() else ask.launch(p)
    }
    private fun stop() { startService(Intent(this, ArashVpnService::class.java).setAction("STOP")) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        thread { Remote.refresh(applicationContext) }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ArashApp(
                        onConnect = { start(it) }, onStop = { stop() },
                        onProbe = { if (!VpnState.probing && VpnState.stage == 0) thread { Probe.all(applicationContext) } })
                }
            }
        }
    }
}

@Composable
fun ArashApp(onConnect: (String) -> Unit, onStop: () -> Unit, onProbe: () -> Unit) {
    var sel by remember { mutableStateOf("AUTO") }
    var wait by remember { mutableStateOf(0) }
    var up by remember { mutableStateOf(0) }
    val stage = VpnState.stage
    val connecting = stage in 1..3
    LaunchedEffect(connecting) { wait = 0; if (connecting) { while (true) { delay(1000); wait++ } } }
    LaunchedEffect(stage == 4) { up = 0; if (stage == 4) { while (true) { delay(1000); up++ } } }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(BG2, BG1)))) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("ARASH", color = GOLD, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 8.sp)
            Text("تیرِ آرش، از مرز می‌گذره", color = MUTE, fontSize = 13.sp)
            Orb(stage) { if (stage == 0) onConnect(sel) else onStop() }

            Text(
                when { stage == 0 -> "قطع"; connecting -> "در حال اتصال"; else -> "وصل شد" },
                color = if (stage == 4) TQ else INK, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold
            )
            when {
                connecting -> {
                    Text(fa(wait), color = GOLD, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold)
                    Text("ثانیه", color = MUTE, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    Steps(stage, sel == "AUTO")
                    if (VpnState.note.isNotEmpty()) Text(VpnState.note, color = MUTE, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
                stage == 4 -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Flag(VpnState.code, 26)
                        Text(nameOf(VpnState.code) + " · " + (if (VpnState.pingMs > 0) fa(VpnState.pingMs) + " ms · " else "") +
                            fa(up / 60) + ":" + fa(up % 60).padStart(2, '۰'), color = MUTE, fontSize = 15.sp)
                    }
                }
                else -> {
                    if (VpnState.error.isNotEmpty()) Text(VpnState.error, color = BAD, fontSize = 13.sp, textAlign = TextAlign.Center)
                    else Text("یه کشور انتخاب کن و تیر رو رها کن", color = MUTE, fontSize = 14.sp)
                }
            }

            Text("کشور خروجی", color = MUTE, fontSize = 14.sp, modifier = Modifier.align(Alignment.Start).padding(top = 22.dp, bottom = 8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row0("AUTO", "بهترین پینگ", VpnState.bestCode?.let { "الان: " + nameOf(it) } ?: "خودکار",
                    VpnState.results.values.filter { it > 0 }.minOrNull(), sel == "AUTO") { sel = "AUTO"; if (stage == 4) onConnect("AUTO") }
                COUNTRIES.forEach { c ->
                    Row0(c.code, c.name, if (isCustom(c.code)) "سرور اختصاصی" else "", VpnState.results[c.code], sel == c.code) { sel = c.code; if (stage == 4) onConnect(c.code) }
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = onProbe, enabled = stage == 0 && !VpnState.probing) {
                Text(if (VpnState.probing) VpnState.note else "تست پینگ همه‌ی کشورها", color = INK)
            }
            Text("ساخته‌شده روی هسته‌ی Aether از CluvexStudio (AGPL-3.0)", color = MUTE, fontSize = 11.sp, modifier = Modifier.padding(top = 18.dp, bottom = 24.dp))
        }
        if (VpnState.poster) Poster { VpnState.poster = false }
    }
}

@Composable
fun Orb(stage: Int, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "orb")
    val t by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "t")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "s")
    val on = stage == 4
    val busy = stage in 1..3
    Box(Modifier.size(250.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            if (on) for (k in 0..2) {
                val p = (t + k / 3f) % 1f
                drawCircle(TQ.copy(alpha = 0.55f * (1f - p)), radius = r * (0.6f + 0.4f * p), style = Stroke(4f))
            }
            if (busy) drawArc(GOLD, spin, 110f, false, topLeft = Offset(center.x - r * 0.7f, center.y - r * 0.7f),
                size = Size(r * 1.4f, r * 1.4f), style = Stroke(8f, cap = StrokeCap.Round))
        }
        Box(
            Modifier.size(164.dp).clip(CircleShape)
                .background(if (on) Brush.radialGradient(listOf(Color(0xFF9FFFF1), TQ, Color(0xFF14B8A6)))
                            else Brush.radialGradient(listOf(Color(0xFF1D3A66), Color(0xFF0E1B33))))
                .border(2.dp, if (on) TQ else LINE, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) { Arrow(Modifier.size(78.dp), if (on) Color(0xFF04211D) else TQ) }
    }
}

@Composable
fun Arrow(m: Modifier, col: Color) {
    Canvas(m) {
        val w = size.width; val h = size.height
        drawLine(col, Offset(w * 0.12f, h * 0.5f), Offset(w * 0.86f, h * 0.5f), strokeWidth = 9f, cap = StrokeCap.Round)
        drawLine(col, Offset(w * 0.12f, h * 0.5f), Offset(w * 0.02f, h * 0.3f), strokeWidth = 7f, cap = StrokeCap.Round)
        drawLine(col, Offset(w * 0.12f, h * 0.5f), Offset(w * 0.02f, h * 0.7f), strokeWidth = 7f, cap = StrokeCap.Round)
        val head = Path().apply { moveTo(w * 0.62f, h * 0.2f); lineTo(w * 0.98f, h * 0.5f); lineTo(w * 0.62f, h * 0.8f); close() }
        drawPath(head, col)
    }
}

@Composable
fun Steps(stage: Int, auto: Boolean) {
    val names = listOf("آماده‌سازی هسته", if (auto) "پیدا کردن بهترین سرور" else "اتصال به سرور خروجی", "ساخت تونل امن", "وصل شد")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CARD).border(1.dp, LINE, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        names.forEachIndexed { i, n ->
            val k = i + 1
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(if (stage > k) TQ else if (stage == k) GOLD else LINE),
                    contentAlignment = Alignment.Center
                ) { Text(if (stage > k) "✓" else fa(k), color = Color(0xFF04211D), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(12.dp))
                Text(n, color = if (stage >= k) INK else MUTE, fontWeight = if (stage == k) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@Composable
fun Flag(code: String, w: Int) {
    val ctx = LocalContext.current
    val id = remember(code) { ctx.resources.getIdentifier("ic_flag_" + code.lowercase(), "drawable", ctx.packageName) }
    if (id != 0) Image(painterResource(id), null, Modifier.size(w.dp, (w * 2 / 3).dp).clip(RoundedCornerShape(4.dp)))
    else {
        val e = if (code.length == 2) code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") else "⚡"
        Text(e, fontSize = (w * 0.7f).sp)
    }
}

@Composable
fun Row0(code: String, name: String, sub: String, ping: Int?, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(CARD).border(if (selected) 2.dp else 1.dp, if (selected) TQ else LINE, shape)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) { Flag(code, 40) }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(name, color = INK, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            if (sub.isNotEmpty()) Text(sub, color = MUTE, fontSize = 12.sp)
        }
        when {
            ping == null -> Text("—", color = MUTE)
            ping < 0 -> Text("ناموفق", color = BAD, fontSize = 13.sp)
            else -> {
                val c = if (ping < 150) TQ else if (ping < 300) GOLD else BAD
                Text(fa(ping) + " ms", color = c, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun Poster(onClose: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B2352), Color(0xFF050A17))))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(150.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xFF9FFFF1), TQ, Color(0xFF0F7C71)))), contentAlignment = Alignment.Center) {
                Arrow(Modifier.size(80.dp), Color(0xFF04211D))
            }
            Spacer(Modifier.height(28.dp))
            Text("ARASH VPN", color = GOLD, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 6.sp)
            Spacer(Modifier.height(12.dp))
            Text("به اینترنت بین‌الملل با بهترین سرعت وصل شو", color = INK, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 34.sp)
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Flag(VpnState.code, 34)
                Text(nameOf(VpnState.code) + (if (VpnState.pingMs > 0) " · " + fa(VpnState.pingMs) + " ms" else ""), color = TQ, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Text("وصل شدی، در " + fa(VpnState.connectedIn) + " ثانیه", color = MUTE, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(28.dp))
            Button(onClick = onClose, colors = ButtonDefaults.buttonColors(containerColor = TQ, contentColor = Color(0xFF04211D))) {
                Text("برو به اینترنت", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}
