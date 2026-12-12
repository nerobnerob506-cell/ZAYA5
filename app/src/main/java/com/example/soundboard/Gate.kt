package com.example.soundboard

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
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

/** Without a valid key the app shows the key screen instead of the soundboard. */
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

    // Saved key? Check it automatically on start
    LaunchedEffect(Unit) { if (saved != null) check(saved) }

    // While the app is open: look at the time left every 30 s, re-check with the server every 5 min
    LaunchedEffect(state) {
        if (state == GateState.Active) {
            var n = 0
            while (true) {
                delay(30_000); n++
                if (n % 10 == 0) License.savedKey(ctx)?.let { k -> withContext(Dispatchers.IO) { License.verify(ctx, k) } }
                if (!License.isActive()) {
                    MicMode.stop()
                    ctx.stopService(Intent(ctx, FloatingService::class.java))
                    msg = "Your key has expired or was revoked. Enter a new key."
                    state = GateState.NeedKey
                    break
                }
            }
        }
    }

    Crossfade(targetState = state, animationSpec = tween(450), label = "gate") { s ->
        when (s) {
            GateState.Active -> content()
            GateState.Checking -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Cyan)
            }
            GateState.NeedKey -> Column(
                Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AnimatedLogo(120.dp)
                Spacer(Modifier.height(12.dp))
                ShimmerTitle("ZAYA", 30.sp)
                Spacer(Modifier.height(20.dp))
                Column(Modifier.fillMaxWidth().glass().sheen().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Enter your license key", color = Color.White, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(input, { input = it.uppercase() }, singleLine = true,
                        label = { Text("Your key") }, modifier = Modifier.fillMaxWidth())
                    if (msg.isNotEmpty()) Text(msg, color = Color(0xFFFF8A80), fontSize = 13.sp)
                    GlassButton("Activate", Modifier.fillMaxWidth(), primary = true) {
                        if (input.isNotBlank()) scope.launch { check(input) }
                    }
                    Text("One key works on one phone only. Validity starts the moment you activate it.",
                        color = Color.White.copy(0.6f), fontSize = 11.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(14.dp))
                GlassChip("♪ Get a key on TikTok") { openUrl(ctx, Config.TIKTOK_URL) }
            }
        }
    }
}

/** Shows how much time is left on the key */
@Composable
fun ExpiryText() {
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); tick++ } }
    if (License.isUnlimited()) { Text("Validity: Unlimited", color = Cyan, fontSize = 12.sp); return }
    val ms = remember(tick) { License.remainingMs() }
    val d = ms / 86_400_000L
    val h = ms / 3_600_000L % 24
    val m = ms / 60_000L % 60
    Text("Time left: ${d}d ${h}h ${m}m", color = Cyan, fontSize = 12.sp)
}

/** Telegram popup: Join opens Telegram, the cross (top right) closes it */
@Composable
fun TelegramPopup(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(28.dp)
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    Dialog(onDismissRequest = onClose) {
        AnimatedVisibility(visible,
            enter = fadeIn(tween(250)) + scaleIn(spring(dampingRatio = 0.5f, stiffness = 300f), initialScale = 0.6f)) {
            Box(Modifier.fillMaxWidth().clip(shape).background(Color(0xFF191935)).glass(shape, Cyan).sheen()) {
                Column(Modifier.fillMaxWidth().padding(24.dp, 36.dp, 24.dp, 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Join us on Telegram", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Get updates, keys and support in our Telegram channel.",
                        color = Color.White.copy(0.75f), fontSize = 13.sp, textAlign = TextAlign.Center)
                    GlassButton("Join", Modifier.fillMaxWidth(), primary = true) {
                        openUrl(ctx, Config.TELEGRAM_URL)
                        onClose()
                    }
                }
                Text("✕", color = Color.White.copy(0.8f), fontSize = 20.sp,
                    modifier = Modifier.align(Alignment.TopEnd).clickable { onClose() }.padding(14.dp))
            }
        }
    }
}
