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
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                GlassBackground {
                    LicenseGate { App() }
                    CreditFooter(Modifier.align(Alignment.BottomCenter))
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
                AnimatedLogo(60.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    ShimmerTitle("ZAYA", 26.sp)
                    Text(if (sounds.size == 1) "1 sound" else "${sounds.size} sounds",
                        color = Color.White.copy(0.65f), fontSize = 13.sp)
                    ExpiryText()
                }
                GlassChip("♪ TikTok") { openUrl(ctx, Config.TIKTOK_URL) }
            }
            Spacer(Modifier.height(16.dp))

            // Control card
            Column(Modifier.fillMaxWidth().glass().sheen().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                contentPadding = PaddingValues(bottom = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(sounds, key = { _, s -> s.id }) { i, s ->
                    SoundCard(s, i, onPlay = { Player.play(s.audioPath) }, onDelete = {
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

@Composable
fun SoundCard(s: Sound, index: Int, onPlay: () -> Unit, onDelete: () -> Unit) {
    val playing = Player.playing == s.audioPath

    // Pop-in entrance, one card after another
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay((index * 45L).coerceAtMost(500L)); shown = true }
    val enter by animateFloatAsState(if (shown) 1f else 0f,
        spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow), label = "enter")
    val tint by animateColorAsState(if (playing) Cyan else Color.White, tween(350), label = "tint")

    Box(Modifier.fillMaxWidth()
        .graphicsLayer {
            alpha = enter.coerceIn(0f, 1f)
            val sc = 0.7f + 0.3f * enter
            scaleX = sc; scaleY = sc
            translationY = (1f - enter) * 60f
        }
        .bounceClick(onPlay)
        .glass(tint = tint)
        .padding(10.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                if (playing) PulseRings(Modifier.fillMaxSize())
                val bm = remember(s.picPath) { s.picPath?.let { BitmapFactory.decodeFile(it) } }
                val ringColor by animateColorAsState(if (playing) Cyan else Color.White.copy(0.7f), tween(300), label = "ring")
                val ring = Modifier.size(66.dp).clip(CircleShape).border(if (playing) 2.5.dp else 1.5.dp, ringColor, CircleShape)
                if (bm != null) Image(bm.asImageBitmap(), null, ring, contentScale = ContentScale.Crop)
                else Box(ring.background(Brush.linearGradient(listOf(Violet, Cyan))), contentAlignment = Alignment.Center) {
                    Text(s.name.take(1).uppercase(), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                if (playing) { Equalizer(color = Cyan); Spacer(Modifier.width(5.dp)) }
                Text(s.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text("✕", color = Color.White.copy(0.6f), fontSize = 12.sp,
            modifier = Modifier.align(Alignment.TopEnd).clickable { onDelete() }.padding(2.dp))
    }
}
