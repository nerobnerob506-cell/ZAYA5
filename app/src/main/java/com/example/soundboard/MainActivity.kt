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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { GlassBackground { LicenseGate { App() } } } }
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
                Column {
                    Text("ZAYA", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("${sounds.size} sound", color = Color.White.copy(0.65f), fontSize = 13.sp)
                    ExpiryText()
                }
            }
            Spacer(Modifier.height(16.dp))

            // Control card
            Column(Modifier.fillMaxWidth().glass().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton("Floating chalu", Modifier.weight(1f), primary = true) {
                        if (!Settings.canDrawOverlays(ctx)) {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${ctx.packageName}")))
                        } else {
                            notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            ctx.startForegroundService(Intent(ctx, FloatingService::class.java))
                        }
                    }
                    GlassButton("Bondho", Modifier.weight(1f)) {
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

            if (sounds.isEmpty()) Text("Kono sound nei.\n+ chepe audio/video upload korun.",
                color = Color.White.copy(0.7f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp))
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(sounds, key = { it.id }) { s ->
                    SoundCard(s, onPlay = { Player.play(s.audioPath) }, onDelete = {
                        Store.delete(ctx, s); sounds = Store.load(ctx)
                    })
                }
            }
        }

        // Glass FAB
        Box(Modifier.align(Alignment.BottomEnd).padding(24.dp).size(66.dp)
            .glass(CircleShape, Cyan).clickable { picker.launch(arrayOf("audio/*", "video/*")) },
            contentAlignment = Alignment.Center) {
            Text("+", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Light)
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
            title = { Text("Sound save koro", color = Color.White) },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text("Sound er nam") }, singleLine = true)
                    Spacer(Modifier.height(12.dp))
                    GlassButton(if (pic == null) "Profile pic dao (optional)" else "Pic select hoyeche ✓",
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
                        else android.widget.Toast.makeText(ctx, "Audio extract hoyni", android.widget.Toast.LENGTH_LONG).show()
                    }
                }) { Text("Save", color = Cyan) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { pending = null }) { Text("Cancel", color = Color.White.copy(0.7f)) } }
        )
    }
}

@Composable
fun SoundCard(s: Sound, onPlay: () -> Unit, onDelete: () -> Unit) {
    Box(Modifier.fillMaxWidth().glass().clickable { onPlay() }.padding(10.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val bm = remember(s.picPath) { s.picPath?.let { BitmapFactory.decodeFile(it) } }
            val ring = Modifier.size(66.dp).clip(CircleShape).border(1.5.dp, Color.White.copy(0.7f), CircleShape)
            if (bm != null) Image(bm.asImageBitmap(), null, ring, contentScale = ContentScale.Crop)
            else Box(ring.background(Brush.linearGradient(listOf(Violet, Cyan))), contentAlignment = Alignment.Center) {
                Text(s.name.take(1).uppercase(), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            Text(s.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("✕", color = Color.White.copy(0.6f), fontSize = 12.sp,
            modifier = Modifier.align(Alignment.TopEnd).clickable { onDelete() }.padding(2.dp))
    }
}
