package com.example.soundboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

val Cyan = Color(0xFFB65CFF)
val Violet = Color(0xFF6A2BFF)
private val Pink = Color(0xFFD946EF)
private val Teal = Color(0xFF38BDF8)

fun openUrl(ctx: Context, url: String) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

// ---------------------------------------------------------------------------------------------
// One shared animation clock (seconds). Everything that moves reads it in the DRAW phase only,
// so the whole screen animates smoothly without recomposing.
// ---------------------------------------------------------------------------------------------
val LocalClock = compositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }

@Composable
fun ProvideClock(content: @Composable () -> Unit) {
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { clock.floatValue = ((it - start) / 1_000_000_000f) % 3600f }
    }
    CompositionLocalProvider(LocalClock provides clock) { content() }
}

/** Atom: three tilted orbits with an electron racing around each one */
fun DrawScope.drawAtom(c: Offset, rx: Float, ry: Float, t: Float, speed: Float, glow: Float, orbitAlpha: Float, dot: Float) {
    val cols = listOf(Cyan, Teal, Color(0xFFF0ABFC))
    for (k in 0 until 3) {
        rotate(degrees = k * 60f, pivot = c) {
            drawOval(Color.White.copy(orbitAlpha), Offset(c.x - rx, c.y - ry), Size(rx * 2f, ry * 2f),
                style = Stroke(dot * 0.45f))
            val ph = t * speed * (1f + 0.22f * k) + k * 2.1f
            val e = Offset(c.x + rx * cos(ph), c.y + ry * sin(ph))
            drawCircle(cols[k].copy(0.16f * glow), dot * 3.6f, e)
            drawCircle(cols[k].copy(0.45f * glow), dot * 2.0f, e)
            drawCircle(Color.White, dot, e)
        }
    }
}

/** Animated dark gradient with drifting colour blobs and tiny floating sparkles */
@Composable
fun GlassBackground(content: @Composable BoxScope.() -> Unit) {
    val t = rememberInfiniteTransition(label = "bg")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(0f, 1f, infiniteRepeatable(tween(19000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    Box(Modifier.fillMaxSize().background(
        Brush.verticalGradient(listOf(Color(0xFF050308), Color(0xFF140826), Color(0xFF07040F))))) {
        Blob(Violet, 320.dp, (-80 + 140 * a).dp, (40 + 60 * a).dp)
        Blob(Cyan, 280.dp, (180 - 140 * a).dp, (280 + 100 * a).dp)
        Blob(Pink, 260.dp, (-60 + 100 * a).dp, (560 - 120 * a).dp)
        Blob(Teal, 200.dp, (200 - 180 * b).dp, (60 + 420 * b).dp, 0.28f)
        Sparkles()
        content()
    }
}

@Composable
private fun Blob(c: Color, size: Dp, x: Dp, y: Dp, alpha: Float = 0.55f) {
    Box(Modifier.offset(x, y).size(size).blur(90.dp).background(c.copy(alpha = alpha), CircleShape))
}

@Composable
private fun Sparkles() {
    val clock = LocalClock.current
    val p = remember { val r = Random(7); List(32) { FloatArray(8) { r.nextFloat() } } }
    Canvas(Modifier.fillMaxSize()) {
        val t = clock.value
        p.forEach { s ->
            val x = (0.04f + 0.92f * s[0] + 0.05f * sin(t * (0.3f + s[4] * 0.5f) + s[6] * 6.28f)) * size.width
            val y = (0.03f + 0.94f * s[1] + 0.05f * cos(t * (0.25f + s[5] * 0.5f) + s[6] * 6.28f)) * size.height
            val tw = 0.5f + 0.5f * sin(t * (1f + s[7] * 2f) + s[6] * 6.28f)
            val r = (0.8f + 1.6f * s[2]).dp.toPx()
            val c = if (s[3] < 0.5f) Color.White else Cyan
            drawCircle(c.copy(0.10f * tw), r * 3.5f, Offset(x, y))
            drawCircle(c.copy(0.25f + 0.5f * tw), r, Offset(x, y))
        }
    }
}

/** Liquid glass: translucent fill, top shine, glint, soft bottom shade and a bright edge */
fun Modifier.glass(shape: Shape = RoundedCornerShape(26.dp), tint: Color = Color.White) = this
    .clip(shape)
    .background(Brush.linearGradient(listOf(tint.copy(0.24f), tint.copy(0.06f))))
    .drawBehind {
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(0.20f), Color.Transparent), endY = size.height * 0.45f))
        drawRect(Brush.radialGradient(
            listOf(Color.White.copy(0.26f), Color.Transparent),
            center = Offset(size.width * 0.14f, size.height * 0.06f), radius = size.maxDimension * 0.65f))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(0.20f)),
            startY = size.height * 0.62f, endY = size.height))
    }
    .border(1.dp, Brush.linearGradient(
        listOf(Color.White.copy(0.75f), Color.White.copy(0.06f), Color.White.copy(0.35f)),
        start = Offset.Zero, end = Offset.Infinite), shape)

/** A soft light band that sweeps across the glass again and again */
fun Modifier.sheen(periodMs: Int = 4200): Modifier = composed {
    val t = rememberInfiniteTransition(label = "sheen")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "p")
    drawWithContent {
        drawContent()
        val x = size.width * (p * 2.4f - 0.7f)
        drawRect(Brush.linearGradient(
            listOf(Color.Transparent, Color.White.copy(0.20f), Color.Transparent),
            start = Offset(x, 0f), end = Offset(x + size.width * 0.35f, size.height * 0.6f)))
    }
}

/** Squishy press: shrinks on touch and springs back with a bounce */
fun Modifier.bounceClick(onClick: () -> Unit): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (pressed) 0.90f else 1f, spring(dampingRatio = 0.4f, stiffness = 520f), label = "bounce")
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .pointerInput(onClick) {
            detectTapGestures(
                onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                onTap = { onClick() })
        }
}

@Composable
fun GlassButton(text: String, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
    Box(modifier.bounceClick(onClick).glass(RoundedCornerShape(50), if (primary) Cyan else Color.White)
        .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

/** Small capsule button (e.g. TikTok) */
@Composable
fun GlassChip(text: String, onClick: () -> Unit) {
    Box(Modifier.bounceClick(onClick).glass(RoundedCornerShape(50), Violet)
        .padding(horizontal = 14.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

/** Title with a light streak running through the letters */
@Composable
fun ShimmerTitle(text: String, size: TextUnit = 26.sp) {
    val t = rememberInfiniteTransition(label = "title")
    val x by t.animateFloat(-250f, 650f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "x")
    val brush = Brush.linearGradient(
        listOf(Color.White, Color(0xFFE9D5FF), Cyan, Color.White),
        start = Offset(x, 0f), end = Offset(x + 280f, 90f))
    Text(text, style = TextStyle(brush = brush, fontSize = size, fontWeight = FontWeight.Bold))
}

/** Floating add button with a breathing glow and tiny electrons circling it */
@Composable
fun AddFab(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val clock = LocalClock.current
    val t = rememberInfiniteTransition(label = "fab")
    val glow by t.animateFloat(0.20f, 0.65f,
        infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "g")
    Box(modifier.bounceClick(onClick).size(78.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Brush.radialGradient(listOf(Cyan.copy(glow), Color.Transparent), center = center,
                radius = size.minDimension * 0.62f), radius = size.minDimension * 0.62f, center = center)
            drawAtom(center, size.minDimension * 0.49f, size.minDimension * 0.17f, clock.value, 2.4f, 1f, 0.22f, 1.8.dp.toPx())
        }
        Box(Modifier.size(58.dp).glass(CircleShape, Cyan).sheen(3600), contentAlignment = Alignment.Center) {
            Text("+", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Light)
        }
    }
}

/** Faint credit line at the bottom of every screen. Tap = open TikTok. */
@Composable
fun CreditFooter(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Text("©Zayan_tiktok: niyomarco",
        color = Color.White.copy(0.38f), fontSize = 11.sp, letterSpacing = 0.5.sp,
        modifier = modifier.navigationBarsPadding().padding(bottom = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { openUrl(ctx, Config.TIKTOK_URL) }
            .padding(horizontal = 10.dp, vertical = 4.dp))
}

/** Little dancing bars, shown while a sound is playing */
@Composable
fun Equalizer(modifier: Modifier = Modifier, color: Color = Color.White) {
    val t = rememberInfiniteTransition(label = "eq")
    val h1 by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(380, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "e1")
    val h2 by t.animateFloat(0.30f, 1f, infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "e2")
    val h3 by t.animateFloat(0.20f, 1f, infiniteRepeatable(tween(440, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "e3")
    val h4 by t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(610, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "e4")
    Canvas(modifier.size(18.dp, 14.dp)) {
        val hs = listOf(h1, h2, h3, h4)
        val bw = size.width / 7f
        hs.forEachIndexed { i, h ->
            val bh = size.height * h
            drawRoundRect(color, Offset(i * bw * 2f, size.height - bh), Size(bw, bh), CornerRadius(bw / 2f))
        }
    }
}

/** Logo as the nucleus of an atom: glowing core, three orbits, electrons racing around */
@Composable
fun AnimatedLogo(dpSize: Dp) {
    val clock = LocalClock.current
    Box(Modifier.size(dpSize), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val m = size.minDimension
            drawCircle(Brush.radialGradient(listOf(Cyan.copy(0.38f), Color.Transparent), center = center,
                radius = m * 0.5f), radius = m * 0.5f, center = center)
            drawAtom(center, m * 0.5f, m * 0.19f, clock.value, 2.2f, 1f, 0.30f, 2.4.dp.toPx())
        }
        Box(Modifier.size(dpSize * 0.56f).clip(CircleShape)
            .border(1.5.dp, Brush.linearGradient(listOf(Color.White.copy(0.9f), Cyan, Color.White.copy(0.2f))), CircleShape)) {
            Image(painterResource(R.drawable.logo), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}
