package com.example.soundboard

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ProvideClock {
                    GlassBackground {
                        LicenseGate { App() }
                        CreditFooter(Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sounds by remember { mutableStateOf(Store.load(ctx)) }
    var pending by remember { mutableStateOf<Uri?>(null) }
    var showTelegram by rememberSaveable { mutableStateOf(true) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pending = it }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    Box(Modifier.fillMaxSize().systemBarsPadding()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedLogo(84.dp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    ShimmerTitle("ZAYA", 26.sp)
                    val ver = remember {
                        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
                    }
                    Text((if (sounds.size == 1) "1 sound" else "${sounds.size} sounds") + "  \u00B7  v$ver",
                        color = Color.White.copy(0.65f), fontSize = 13.sp)
                    ExpiryText()
                }
                GlassChip("♪ TikTok") { openUrl(ctx, Config.TIKTOK_URL) }
            }
            Spacer(Modifier.height(16.dp))

            // Control card
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(36.dp)).sheen().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton("Start Floating", Modifier.weight(1f), primary = true) {
                        if (!Settings.canDrawOverlays(ctx)) {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${ctx.packageName}")))
                        } else {
                            notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            ctx.startForegroundService(Intent(ctx, FloatingService::class.java))
                        }
                    }
                    GlassButton("Stop", Modifier.weight(1f)) {
                        ctx.stopService(Intent(ctx, FloatingService::class.java))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Mic mode (root)", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(MicMode.status, color = Color.White.copy(0.65f), fontSize = 12.sp)
                    }
                    Switch(checked = MicMode.status != "Off", onCheckedChange = {
                        if (it) MicMode.start(ctx) else MicMode.stop()
                    }, colors = SwitchDefaults.colors(checkedTrackColor = Cyan, checkedThumbColor = Color.White))
                }
                if (MicMode.logs.isNotEmpty()) Text(MicMode.logs.takeLast(6).joinToString("\n"),
                    color = Color.White.copy(0.6f), fontSize = 10.sp, maxLines = 12)
            }
            Spacer(Modifier.height(16.dp))

            if (sounds.isEmpty()) Text("No sounds yet.\nTap + to add audio or video.",
                color = Color.White.copy(0.7f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp))
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 120.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(sounds, key = { _, s -> s.id }) { i, s ->
                    SoundOrb(s, i, onPlay = { Player.play(s.audioPath) }, onDelete = {
                        if (Player.playing == s.audioPath) Player.stop()
                        Store.delete(ctx, s); sounds = Store.load(ctx)
                    })
                }
            }
        }

        AddFab(Modifier.align(Alignment.BottomEnd).padding(start = 24.dp, end = 24.dp, bottom = 34.dp, top = 24.dp)) {
            picker.launch(arrayOf("audio/*", "video/*"))
        }
    }

    if (showTelegram) TelegramPopup { showTelegram = false }

    pending?.let { uri ->
        var name by remember { mutableStateOf("") }
        var pic by remember { mutableStateOf<Uri?>(null) }
        var busy by remember { mutableStateOf(false) }
        val picPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { pic = it }
        AlertDialog(
            containerColor = Color(0xE6191935),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
            onDismissRequest = { if (!busy) pending = null },
            title = { Text("Save sound", color = Color.White) },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text("Sound name") }, singleLine = true)
                    Spacer(Modifier.height(12.dp))
                    GlassButton(if (pic == null) "Add profile picture (optional)" else "Picture selected ✓",
                        Modifier.fillMaxWidth()) { picPicker.launch("image/*") }
                    if (busy) { Spacer(Modifier.height(10.dp)); LinearProgressIndicator(Modifier.fillMaxWidth(), color = Cyan) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && name.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { Store.add(ctx, uri, name, pic) }
                        busy = false; pending = null
                        if (ok) sounds = Store.load(ctx)
                        else android.widget.Toast.makeText(ctx, "Couldn't extract audio", android.widget.Toast.LENGTH_LONG).show()
                    }
                }) { Text("Save", color = Cyan) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { pending = null }) { Text("Cancel", color = Color.White.copy(0.7f)) } }
        )
    }
}

/** A sound is a round liquid-glass orb with an atom of electrons around it. No boxes. */
@Composable
fun SoundOrb(s: Sound, index: Int, onPlay: () -> Unit, onDelete: () -> Unit) {
    val clock = LocalClock.current
    val playing = Player.playing == s.audioPath

    // Pop-in entrance, one orb after another
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay((index * 55L).coerceAtMost(600L)); shown = true }
    val enter by animateFloatAsState(if (shown) 1f else 0f,
        spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow), label = "enter")
    val glow by animateFloatAsState(if (playing) 1f else 0f, tween(450), label = "glow")
    val phase = index * 0.9f

    Column(Modifier.fillMaxWidth()
        .graphicsLayer {
            // jelly wobble + slow floating, like a drop of liquid
            val t = clock.value
            val w = sin(t * 2.2f + phase) * 0.028f
            val sc = 0.6f + 0.4f * enter
            scaleX = sc * (1f + w); scaleY = sc * (1f - w)
            alpha = enter.coerceIn(0f, 1f)
            translationY = (1f - enter) * 70f + sin(t * 1.3f + phase) * 3.dp.toPx()
        }
        .bounceClick(onPlay),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val t = clock.value
                val m = size.minDimension
                drawCircle(Brush.radialGradient(listOf(Cyan.copy(0.20f + 0.35f * glow), Color.Transparent),
                    center = center, radius = m * 0.55f), radius = m * 0.55f, center = center)
                drawAtom(center, m * 0.49f, m * 0.18f, t, 1.4f + 3.2f * glow, 0.55f + 0.45f * glow,
                    0.16f + 0.22f * glow, 2.1.dp.toPx())
                if (glow > 0.01f) for (k in 0..1) {
                    val q = (t * 0.8f + k * 0.5f) % 1f
                    drawCircle(Cyan.copy((1f - q) * 0.6f * glow), 34.dp.toPx() + q * 14.dp.toPx(), center,
                        style = Stroke(2.dp.toPx()))
                }
            }
            val bm = remember(s.picPath) { s.picPath?.let { BitmapFactory.decodeFile(it) } }
            val ringColor by animateColorAsState(if (playing) Cyan else Color.White.copy(0.75f), tween(300), label = "ring")
            Box(Modifier.size(66.dp).clip(CircleShape)
                .border(if (playing) 2.5.dp else 1.5.dp, ringColor, CircleShape)
                .drawWithContent {
                    drawContent()
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(0.5f), Color.Transparent),
                        center = Offset(size.width * 0.3f, size.height * 0.24f), radius = size.width * 0.55f))
                }, contentAlignment = Alignment.Center) {
                if (bm != null) Image(bm.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Violet, Cyan))), contentAlignment = Alignment.Center) {
                    Text(s.name.take(1).uppercase(), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 4.dp).size(20.dp).clip(CircleShape)
                .background(Color.Black.copy(0.35f)).clickable { onDelete() }, contentAlignment = Alignment.Center) {
                Text("\u2715", color = Color.White.copy(0.75f), fontSize = 9.sp)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (playing) { Equalizer(color = Cyan); Spacer(Modifier.width(5.dp)) }
            Text(s.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
