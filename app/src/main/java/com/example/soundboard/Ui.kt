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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Cyan = Color(0xFFB65CFF)
val Violet = Color(0xFF6A2BFF)
private val Pink = Color(0xFFD946EF)
private val Teal = Color(0xFF38BDF8)

fun openUrl(ctx: Context, url: String) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Animated dark gradient with slowly drifting colour blobs = liquid background */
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
        content()
    }
}

@Composable
private fun Blob(c: Color, size: Dp, x: Dp, y: Dp, alpha: Float = 0.55f) {
    Box(Modifier.offset(x, y).size(size).blur(90.dp).background(c.copy(alpha = alpha), CircleShape))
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

/** Floating add button with a breathing glow */
@Composable
fun AddFab(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "fab")
    val glow by t.animateFloat(0.20f, 0.65f,
        infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "g")
    Box(modifier.bounceClick(onClick).size(66.dp)
        .drawBehind {
            drawCircle(Brush.radialGradient(listOf(Cyan.copy(glow), Color.Transparent)), radius = size.minDimension * 0.95f)
        }
        .glass(CircleShape, Cyan).sheen(3600),
        contentAlignment = Alignment.Center) {
        Text("+", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Light)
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

/** Two rings that ripple outwards from the avatar while playing */
@Composable
fun PulseRings(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "pulse")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearOutSlowInEasing)), label = "p")
    Canvas(modifier) {
        val r0 = 33.dp.toPx()
        for (k in 0..1) {
            val q = (p + k * 0.5f) % 1f
            drawCircle(Cyan.copy(alpha = (1f - q) * 0.65f), radius = r0 + q * 10.dp.toPx(), style = Stroke(2.dp.toPx()))
        }
    }
}

/** Logo: pulse + spinning glass border + shine sweep */
@Composable
fun AnimatedLogo(size: Dp) {
    val t = rememberInfiniteTransition(label = "logo")
    val rot by t.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(5000, easing = LinearEasing)), label = "r")
    val sc by t.animateFloat(1f, 1.06f, infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
    val shine by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3500, easing = LinearEasing)), label = "sh")
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.size(size).scale(sc).drawBehind {
        val c = center; val r = this.size.minDimension / 2
        val dx = kotlin.math.cos(rot) * r; val dy = kotlin.math.sin(rot) * r
        drawRoundRect(
            Brush.linearGradient(listOf(Cyan, Color.White, Violet, Cyan),
                start = Offset(c.x + dx, c.y + dy), end = Offset(c.x - dx, c.y - dy)),
            cornerRadius = CornerRadius(16.dp.toPx()),
            style = Stroke(width = 2.5.dp.toPx()))
    }.padding(3.dp).clip(shape).drawWithContent {
        drawContent()
        val x = this.size.width * (shine * 2.4f - 0.9f)
        drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(0.35f), Color.Transparent),
            start = Offset(x, 0f), end = Offset(x + this.size.width * 0.45f, this.size.height)))
    }) {
        Image(painterResource(R.drawable.logo), null, Modifier.fillMaxSize())
    }
}
