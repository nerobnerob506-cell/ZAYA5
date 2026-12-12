package com.example.soundboard

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Cyan = Color(0xFFB65CFF)
val Violet = Color(0xFF6A2BFF)

/** Chalu, nornor kora rongin blob er upor dark gradient = liquid background */
@Composable
fun GlassBackground(content: @Composable BoxScope.() -> Unit) {
    val t = rememberInfiniteTransition(label = "bg")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    Box(Modifier.fillMaxSize().background(
        Brush.verticalGradient(listOf(Color(0xFF050308), Color(0xFF140826), Color(0xFF07040F))))) {
        Blob(Violet, 320.dp, (-80 + 140 * a).dp, (40 + 60 * a).dp)
        Blob(Cyan, 280.dp, (180 - 140 * a).dp, (280 + 100 * a).dp)
        Blob(Color(0xFFD946EF), 260.dp, (-60 + 100 * a).dp, (560 - 120 * a).dp)
        content()
    }
}

@Composable
private fun Blob(c: Color, size: Dp, x: Dp, y: Dp) {
    Box(Modifier.offset(x, y).size(size).blur(90.dp).background(c.copy(alpha = 0.55f), CircleShape))
}

/** Frosted glass: translucent fill + shine + bright edge */
fun Modifier.glass(shape: Shape = RoundedCornerShape(26.dp), tint: Color = Color.White) = this
    .clip(shape)
    .background(Brush.linearGradient(listOf(tint.copy(0.24f), tint.copy(0.06f))))
    .drawBehind {
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(0.20f), Color.Transparent), endY = size.height * 0.45f))
    }
    .border(1.dp, Brush.linearGradient(
        listOf(Color.White.copy(0.75f), Color.White.copy(0.06f), Color.White.copy(0.35f)),
        start = Offset.Zero, end = Offset.Infinite), shape)

@Composable
fun GlassButton(text: String, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
    Box(modifier.glass(RoundedCornerShape(50), if (primary) Cyan else Color.White)
        .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

/** Logo: pulse + ghurte thaka glass border + upor diye shine sweep */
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
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()),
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
