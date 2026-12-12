package com.example.soundboard

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class GateState { Checking, NeedKey, Active }

/** Valid key na thakle app er bhitor dhukte dey na; key dewar screen dekhay. */
@Composable
fun LicenseGate(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember { License.savedKey(ctx) }
    var state by remember { mutableStateOf(if (saved != null) GateState.Checking else GateState.NeedKey) }
    var msg by remember { mutableStateOf("") }
    var input by remember { mutableStateOf(saved ?: "") }

    suspend fun check(key: String) {
        state = GateState.Checking
        val r = withContext(Dispatchers.IO) { License.verify(ctx, key) }
        when (r) {
            is LicenseResult.Ok -> { msg = ""; state = GateState.Active }
            is LicenseResult.Fail -> { msg = r.message; if (r.clearKey) input = ""; state = GateState.NeedKey }
        }
    }

    // Prothom bar khulle save kora key thakle auto check
    LaunchedEffect(Unit) { if (saved != null) check(saved) }

    // App chalu thakle: proti 30 sec e meyad dekhbe, proti 5 min e server theke abar verify korbe
    LaunchedEffect(state) {
        if (state == GateState.Active) {
            var n = 0
            while (true) {
                delay(30_000); n++
                if (n % 10 == 0) License.savedKey(ctx)?.let { k -> withContext(Dispatchers.IO) { License.verify(ctx, k) } }
                if (!License.isActive()) {
                    MicMode.stop()
                    ctx.stopService(Intent(ctx, FloatingService::class.java))
                    msg = "Key er meyad shesh ba key batil. Notun key dao."
                    state = GateState.NeedKey
                    break
                }
            }
        }
    }

    when (state) {
        GateState.Active -> content()
        GateState.Checking -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Cyan)
        }
        GateState.NeedKey -> Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedLogo(84.dp)
            Spacer(Modifier.height(12.dp))
            Text("ZAYA", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(20.dp))
            Column(Modifier.fillMaxWidth().glass().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("License key dao", color = Color.White, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(input, { input = it.uppercase() }, singleLine = true,
                    label = { Text("ZAYA-XXXX-XXXX-XXXX") }, modifier = Modifier.fillMaxWidth())
                if (msg.isNotEmpty()) Text(msg, color = Color(0xFFFF8A80), fontSize = 13.sp)
                GlassButton("Activate", Modifier.fillMaxWidth(), primary = true) {
                    if (input.isNotBlank()) scope.launch { check(input) }
                }
                Text("Ekta key shudhu ekta phone e cholbe. Meyad key activate korar por theke 3 din.",
                    color = Color.White.copy(0.6f), fontSize = 11.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** Header e meyad koto baki dekhay */
@Composable
fun ExpiryText() {
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); tick++ } }
    if (License.isUnlimited()) { Text("Meyad: Unlimited", color = Cyan, fontSize = 12.sp); return }
    val ms = remember(tick) { License.remainingMs() }
    val d = ms / 86_400_000L
    val h = ms / 3_600_000L % 24
    val m = ms / 60_000L % 60
    Text("Meyad baki: ${d}d ${h}h ${m}m", color = Cyan, fontSize = 12.sp)
}

/** Telegram join popup: Join chaple Telegram khule, upore ✕ chaple bondho */
@Composable
fun TelegramPopup(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onClose) {
        Box(Modifier.fillMaxWidth().clip(shape).background(Color(0xFF191935)).glass(shape, Cyan)) {
            Column(Modifier.fillMaxWidth().padding(24.dp, 36.dp, 24.dp, 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Telegram e join koro", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Notun update, key ar support pete amader Telegram e thako.",
                    color = Color.White.copy(0.75f), fontSize = 13.sp, textAlign = TextAlign.Center)
                GlassButton("Join", Modifier.fillMaxWidth(), primary = true) {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Config.TELEGRAM_URL))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    onClose()
                }
            }
            Text("✕", color = Color.White.copy(0.8f), fontSize = 20.sp,
                modifier = Modifier.align(Alignment.TopEnd).clickable { onClose() }.padding(14.dp))
        }
    }
}
