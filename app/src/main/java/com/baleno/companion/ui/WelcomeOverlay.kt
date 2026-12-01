package com.baleno.companion.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Accent2

private fun seg(p: Float, a: Float, b: Float) = ((p - a) / (b - a)).coerceIn(0f, 1f)
private fun ease(x: Float) = FastOutSlowInEasing.transform(x)

/**
 * ~3.5 s start-up sequence: a light signature sweeps open, the car drives in with its
 * headlamps flashing, then the greeting and name appear letter by letter. Tap to skip.
 */
@Composable
fun WelcomeOverlay(bodyColor: Color, greeting: String, onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val finish by rememberUpdatedState(onFinished)

    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(3400, easing = LinearEasing))
        fade.animateTo(0f, tween(500))
        finish()
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(Color(0xFF030405))
            .pointerInput(Unit) { detectTapGestures { finish() } }
    ) {
        val p = progress.value
        val line = ease(seg(p, 0f, 0.3f))
        val car = ease(seg(p, 0.18f, 0.58f))
        val flash = seg(p, 0.56f, 0.64f)
        val greet = seg(p, 0.7f, 0.9f)

        // Light signature + glow
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height * 0.74f
            val half = size.width * 0.42f * line
            val cx = size.width / 2f
            drawRect(Brush.radialGradient(listOf(Accent.copy(alpha = 0.22f * line), Color.Transparent), center = Offset(cx, cy), radius = size.width * 0.5f))
            if (half > 1f) {
                drawLine(
                    Brush.horizontalGradient(listOf(Color.Transparent, Accent, Accent2, Accent, Color.Transparent), startX = cx - half, endX = cx + half),
                    Offset(cx - half, cy), Offset(cx + half, cy), strokeWidth = 3f,
                )
            }
        }

        // Car drives in from the left
        CarIllustration(
            bodyColor,
            Modifier
                .fillMaxWidth(0.52f)
                .fillMaxHeight(0.36f)
                .align(Alignment.Center)
                .offset(y = 70.dp)
                .graphicsLayer {
                    translationX = (car - 1f) * size.width * 1.6f
                    alpha = car
                },
            wheelAngle = { (1f - car) * 1080f },
            headlights = { 0.3f + 0.7f * (if (flash in 0.01f..0.99f) 1f else if (flash >= 0.99f) 0.8f else 0f) },
        )

        // Name, letter by letter, then the greeting
        Column(Modifier.align(Alignment.TopCenter).padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row {
                "BALENO".forEachIndexed { i, ch ->
                    val a = seg(p, 0.42f + i * 0.045f, 0.58f + i * 0.045f)
                    Text(
                        ch.toString(),
                        fontSize = 56.sp,
                        fontWeight = FontWeight.Thin,
                        color = Color.White.copy(alpha = a),
                        modifier = Modifier
                            .padding(horizontal = 9.dp)
                            .graphicsLayer { translationY = (1f - a) * 24f },
                    )
                }
            }
            Text(
                greeting.uppercase(),
                style = MaterialTheme.typography.labelLarge,
                letterSpacing = 4.sp,
                color = WelcomeGrey.copy(alpha = greet),
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        Text(
            "Tap to skip",
            style = MaterialTheme.typography.labelMedium,
            color = WelcomeGrey.copy(alpha = 0.6f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
        )
    }
}

private val WelcomeGrey = Color(0xFF8B95A5)
