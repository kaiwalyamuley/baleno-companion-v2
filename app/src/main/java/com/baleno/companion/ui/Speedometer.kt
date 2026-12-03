package com.baleno.companion.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Accent2
import com.baleno.companion.ui.theme.Bad
import com.baleno.companion.ui.theme.Cyan
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.ui.theme.Rajdhani
import com.baleno.companion.ui.theme.TextHi
import com.baleno.companion.ui.theme.Warn
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MAX_KMH = 180f
private const val START_DEG = 135f
private const val SWEEP_DEG = 270f

/** 270° animated gauge: sweeps on start-up, springs to the speed, glows red when over the limit. */
@Composable
fun Speedometer(
    speedKmh: Double,
    hasFix: Boolean,
    limitKmh: Int,
    overspeed: Boolean,
    modifier: Modifier = Modifier,
    minimal: Boolean = false,
) {
    val target = if (hasFix) speedKmh.toFloat().coerceIn(0f, MAX_KMH) else 0f
    // Quick, overshoot-free spring: the arc catches up in ~0.3 s instead of ~1.5 s.
    val speed by animateFloatAsState(target, spring(dampingRatio = 1f, stiffness = 380f), label = "speed")

    val intro = remember { Animatable(0f) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(1600, easing = FastOutSlowInEasing)) }

    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(0.4f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "glow")
    val numberColor by animateColorAsState(if (overspeed) Bad else TextHi, tween(300), label = "numColor")
    val palette = LocalPalette.current

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val d = min(size.width, size.height)
            val stroke = d * (if (minimal) 0.03f else 0.06f)
            val arcSize = Size(d - 2 * stroke, d - 2 * stroke)
            val topLeft = Offset((size.width - arcSize.width) / 2f, (size.height - arcSize.height) / 2f)
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = arcSize.width / 2f

            // Minimal style: frosted glass disc inside the arc, catching light top-left.
            if (minimal) {
                val discR = r - stroke * 2.4f
                val from = c - Offset(discR, discR)
                val to = c + Offset(discR, discR)
                drawCircle(Brush.linearGradient(listOf(palette.glassTop, palette.glassBottom), start = from, end = to), discR, c)
                drawCircle(
                    Brush.linearGradient(listOf(Color.White.copy(alpha = if (palette.dark) 0.08f else 0.35f), Color.Transparent), start = from, end = c),
                    discR, c,
                )
                drawCircle(
                    Brush.linearGradient(listOf(palette.borderTop, Color.Transparent, Accent.copy(alpha = 0.35f)), start = from, end = to),
                    discR, c, style = Stroke(1.5f * density),
                )
            }

            // Track
            drawArc(palette.track, START_DEG, SWEEP_DEG, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))

            // Tick marks every 10 km/h, labelled ones every 30
            if (!minimal) for (i in 0..18) {
                val ang = Math.toRadians((START_DEG + SWEEP_DEG * i / 18f).toDouble())
                val major = i % 3 == 0
                val r1 = r - stroke * 1.15f
                val r2 = r1 - if (major) stroke * 0.9f else stroke * 0.45f
                val dir = Offset(cos(ang).toFloat(), sin(ang).toFloat())
                drawLine(
                    if (major) palette.tick else palette.tickMinor,
                    c + dir * r1, c + dir * r2,
                    strokeWidth = if (major) 3f else 2f, cap = StrokeCap.Round,
                )
            }

            // Speed-limit marker
            val limAng = Math.toRadians((START_DEG + SWEEP_DEG * (limitKmh / MAX_KMH).coerceIn(0f, 1f)).toDouble())
            val limDir = Offset(cos(limAng).toFloat(), sin(limAng).toFloat())
            if (minimal) {
                drawCircle(Warn, stroke * 0.45f, c + limDir * r)
            } else {
                drawLine(Warn, c + limDir * (r - stroke * 0.5f), c + limDir * (r + stroke * 0.5f), strokeWidth = 4f, cap = StrokeCap.Round)
            }

            // Value arc: start-up sweep goes 0 → full → 0, then follows the speed
            val introFrac = if (intro.value < 0.5f) intro.value * 2f else (1f - intro.value) * 2f
            val frac = maxOf(speed / MAX_KMH, introFrac)
            if (frac > 0.002f) {
                val brush = if (overspeed) Brush.linearGradient(listOf(Bad, Accent))
                else Brush.linearGradient(listOf(Cyan, Accent2, Accent), start = Offset(0f, size.height), end = Offset(size.width, 0f))
                val sweep = SWEEP_DEG * frac
                drawArc(brush, START_DEG, sweep, false, topLeft, arcSize, alpha = if (overspeed) 0.35f * glow else 0.18f, style = Stroke(stroke * 2.4f, cap = StrokeCap.Round))
                drawArc(brush, START_DEG, sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                val endAng = Math.toRadians((START_DEG + sweep).toDouble())
                val tip = c + Offset(cos(endAng).toFloat(), sin(endAng).toFloat()) * r
                drawCircle(Accent.copy(alpha = 0.3f), stroke * 0.95f, tip)
                drawCircle(if (com.baleno.companion.ui.theme.Look.red) com.baleno.companion.ui.theme.Accent2 else if (palette.dark) Color.White else Accent, stroke * 0.42f, tip)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                // The number shows the latest GPS speed immediately; only the arc animates.
                if (hasFix) target.roundToInt().toString() else "--",
                fontSize = if (minimal) 96.sp else 62.sp,
                fontFamily = Orbitron,
                fontWeight = if (minimal) FontWeight.Normal else FontWeight.Medium,
                color = numberColor,
            )
            Text("KM/H", fontSize = 15.sp, fontFamily = Rajdhani, fontWeight = FontWeight.Bold, letterSpacing = 5.sp, color = Muted)
        }
    }
}
