package com.baleno.companion.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.util.Fmt

/** Split-flap style HH:MM clock: each digit flips down when it changes. */
@Composable
fun FlipClock(now: Long, digitWidth: Dp = 50.dp, digitHeight: Dp = 70.dp, fontSize: TextUnit = 44.sp) {
    val text = Fmt.clock(now) // "HH:mm"
    val colon by animateFloatAsState(if ((now / 1000) % 2 == 0L) 1f else 0.2f, tween(350), label = "colon")
    Row(verticalAlignment = Alignment.CenterVertically) {
        FlipDigit(text.getOrElse(0) { '0' }, digitWidth, digitHeight, fontSize)
        Spacer(Modifier.width(4.dp))
        FlipDigit(text.getOrElse(1) { '0' }, digitWidth, digitHeight, fontSize)
        Column(Modifier.padding(horizontal = 6.dp).alpha(colon)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Accent))
            Spacer(Modifier.height(12.dp))
            Box(Modifier.size(7.dp).clip(CircleShape).background(Accent))
        }
        FlipDigit(text.getOrElse(3) { '0' }, digitWidth, digitHeight, fontSize)
        Spacer(Modifier.width(4.dp))
        FlipDigit(text.getOrElse(4) { '0' }, digitWidth, digitHeight, fontSize)
    }
}

@Composable
fun FlipDigit(digit: Char, width: Dp, height: Dp, fontSize: TextUnit) {
    var current by remember { mutableStateOf(digit) }
    var previous by remember { mutableStateOf(digit) }
    val rotation = remember { Animatable(180f) }
    LaunchedEffect(digit) {
        if (digit != current) {
            previous = current
            current = digit
            rotation.snapTo(0f)
            rotation.animateTo(180f, tween(700, easing = FastOutSlowInEasing))
        }
    }
    val r = rotation.value
    Box(Modifier.size(width, height)) {
        // Static halves: new digit on top, old digit below until the leaf lands.
        FlipHalf(current, fontSize, top = true, rotationX = 0f, shade = 0f)
        FlipHalf(if (r >= 180f) current else previous, fontSize, top = false, rotationX = 0f, shade = 0f)
        // The moving leaf
        if (r < 90f) {
            FlipHalf(previous, fontSize, top = true, rotationX = -r, shade = r / 90f * 0.45f)
        } else if (r < 180f) {
            FlipHalf(current, fontSize, top = false, rotationX = 180f - r, shade = (180f - r) / 90f * 0.45f)
        }
        // Hinge line
        Box(
            Modifier.fillMaxWidth().height(1.5.dp).align(Alignment.Center)
                .background(if (LocalPalette.current.dark) Color(0xCC000000) else Color(0x33000000))
        )
    }
}

@Composable
private fun FlipHalf(ch: Char, fontSize: TextUnit, top: Boolean, rotationX: Float, shade: Float) {
    val p = LocalPalette.current
    val card = if (p.dark) Brush.verticalGradient(listOf(Color(0xFF232A35), Color(0xFF141922)))
    else Brush.verticalGradient(listOf(Color.White, Color(0xFFE3E8EE)))
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                this.rotationX = rotationX
                cameraDistance = 14f * density
            }
            .drawWithContent {
                val half = size.height / 2f
                clipRect(top = if (top) 0f else half, bottom = if (top) half else size.height) {
                    this@drawWithContent.drawContent()
                    if (shade > 0f) drawRect(Color.Black.copy(alpha = shade))
                }
            }
            .clip(RoundedCornerShape(10.dp))
            .background(card),
        contentAlignment = Alignment.Center,
    ) {
        Text(ch.toString(), fontFamily = Orbitron, fontWeight = FontWeight.SemiBold, fontSize = fontSize, color = p.text)
    }
}
