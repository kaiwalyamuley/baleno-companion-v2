package com.baleno.companion.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Accent2
import com.baleno.companion.ui.theme.Glow3
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.ui.theme.Rajdhani
import com.baleno.companion.util.Fmt
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** All clock faces offered in Settings → Appearance → Clock. */
val ClockStyles = listOf(
    "modern" to "Modern",
    "flip" to "Flip",
    "analog" to "Analog",
    "rings" to "Rings",
    "neon" to "Neon",
    "words" to "Words",
    "stacked" to "Stacked",
)

/** Wall-clock milliseconds updated every frame, for smoothly sweeping hands (read only while drawing). */
@Composable
private fun rememberSmoothMillis() = produceState(System.currentTimeMillis()) {
    while (true) withFrameMillis { value = System.currentTimeMillis() }
}

private fun parts(ms: Long): Triple<Int, Int, Int> {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    return Triple(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND))
}

// ───────────── Analog: luxury watch dial with a sweeping seconds hand ─────────────

@Composable
fun AnalogClock(now: Long, compact: Boolean) {
    val dial = if (compact) 92.dp else 168.dp
    val p = LocalPalette.current
    val smooth by rememberSmoothMillis()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(dial)) {
            val c = center
            val r = size.minDimension / 2f
            // Glass face
            drawCircle(Brush.linearGradient(listOf(p.glassTop, p.glassBottom), start = Offset.Zero, end = Offset(size.width, size.height)), r, c)
            drawCircle(Brush.linearGradient(listOf(p.borderTop, Color.Transparent, Accent.copy(alpha = 0.4f))), r, c, style = Stroke(1.5f * density))
            // Indices: 12 bars, 60 dots
            for (i in 0 until 60) {
                val a = (i / 60f) * 2 * PI - PI / 2
                val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
                if (i % 5 == 0) {
                    val long = if (i % 15 == 0) 0.17f else 0.11f
                    drawLine(if (i == 0) Accent else p.tick, c + dir * (r * 0.90f), c + dir * (r * (0.90f - long)), strokeWidth = r * 0.035f, cap = StrokeCap.Round)
                } else if (!compact) {
                    drawCircle(p.tickMinor, r * 0.010f, c + dir * (r * 0.89f))
                }
            }
            val ms = smooth
            val cal = Calendar.getInstance().apply { timeInMillis = ms }
            val sec = cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f
            val min = cal.get(Calendar.MINUTE) + sec / 60f
            val hr = (cal.get(Calendar.HOUR) + min / 60f)
            fun hand(turn: Float, len: Float, width: Float, color: Color, tail: Float = 0.08f) {
                val a = turn * 2 * PI - PI / 2
                val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
                drawLine(color, c - dir * (r * tail), c + dir * (r * len), strokeWidth = width, cap = StrokeCap.Round)
            }
            hand(hr / 12f, 0.50f, r * 0.075f, p.text)
            hand(min / 60f, 0.74f, r * 0.05f, p.text)
            hand(sec / 60f, 0.84f, r * 0.018f, Accent, tail = 0.18f)
            drawCircle(Accent, r * 0.055f, c)
            drawCircle(p.bg, r * 0.022f, c)
        }
        if (!compact) {
            Spacer(Modifier.width(20.dp))
            Column {
                Text(Fmt.clock(now), fontFamily = Orbitron, fontSize = 40.sp, fontWeight = FontWeight.Medium)
                Text(
                    remember(now / 60_000) { SimpleDateFormat("EEEE", Locale.getDefault()).format(now).uppercase() },
                    fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 18.sp, letterSpacing = 3.sp, color = Accent2,
                )
            }
        }
    }
}

// ───────────── Rings: hours, minutes and seconds as glowing progress rings ─────────────

@Composable
fun RingsClock(now: Long, compact: Boolean) {
    val dial = if (compact) 92.dp else 168.dp
    val p = LocalPalette.current
    val smooth by rememberSmoothMillis()
    val (h, m, _) = parts(now)
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(dial)) {
            val cal = Calendar.getInstance().apply { timeInMillis = smooth }
            val sec = cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f
            val min = cal.get(Calendar.MINUTE) + sec / 60f
            val hr = cal.get(Calendar.HOUR) + min / 60f
            val stroke = size.minDimension * 0.075f
            fun ring(i: Int, frac: Float, color: Color) {
                val inset = stroke / 2 + i * stroke * 1.45f
                val s = Size(size.width - inset * 2, size.height - inset * 2)
                val tl = Offset(inset, inset)
                drawArc(color.copy(alpha = 0.14f), 0f, 360f, false, tl, s, style = Stroke(stroke))
                drawArc(color.copy(alpha = 0.25f), -90f, 360f * frac, false, tl, s, style = Stroke(stroke * 1.8f, cap = StrokeCap.Round))
                drawArc(color, -90f, 360f * frac, false, tl, s, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            ring(0, hr / 12f, Accent)
            ring(1, min / 60f, Accent2)
            ring(2, sec / 60f, Glow3)
        }
        Text(
            "%02d:%02d".format(h, m),
            fontFamily = Orbitron, fontWeight = FontWeight.Medium,
            fontSize = if (compact) 15.sp else 26.sp, color = p.text,
        )
    }
}

// ───────────── Neon: glowing digital tube ─────────────

@Composable
fun NeonClock(now: Long, compact: Boolean) {
    val size = if (compact) 54.sp else 92.sp
    val (_, _, s) = parts(now)
    val text = Fmt.clock(now)
    val glow = Shadow(Accent, Offset.Zero, if (compact) 18f else 32f)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text.take(2), style = TextStyle(fontFamily = Orbitron, fontSize = size, color = Accent2, shadow = glow))
            Text(":", style = TextStyle(fontFamily = Orbitron, fontSize = size, color = Accent.copy(alpha = if (s % 2 == 0) 1f else 0.25f), shadow = glow))
            Text(text.drop(3).take(2), style = TextStyle(fontFamily = Orbitron, fontSize = size, color = Accent2, shadow = glow))
            if (!compact) {
                Spacer(Modifier.width(8.dp))
                Text("%02d".format(s), style = TextStyle(fontFamily = Orbitron, fontSize = 28.sp, color = Accent.copy(alpha = 0.8f), shadow = glow))
            }
        }
    }
}

// ───────────── Words: "It's quarter past seven" ─────────────

private val NUM = listOf("twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")

private fun timeInWords(h24: Int, m: Int): Pair<String, String> {
    val r = ((m + 2) / 5) * 5          // nearest five minutes
    val h = h24 % 12
    val hourNow = NUM[h]
    val hourNext = NUM[(h + 1) % 12]
    return when (r) {
        0 -> "It's" to "$hourNow o'clock"
        60 -> "It's" to "$hourNext o'clock"
        15 -> "quarter past" to hourNow
        30 -> "half past" to hourNow
        45 -> "quarter to" to hourNext
        in 5..25 -> "${minWord(r)} past" to hourNow
        else -> "${minWord(60 - r)} to" to hourNext
    }
}

private fun minWord(m: Int) = when (m) {
    5 -> "five"; 10 -> "ten"; 20 -> "twenty"; 25 -> "twenty-five"; else -> m.toString()
}

@Composable
fun WordsClock(now: Long, compact: Boolean) {
    val (h, m, _) = parts(now)
    val (lead, main) = timeInWords(h, m)
    val p = LocalPalette.current
    AnimatedContent(lead to main, transitionSpec = { fadeIn(tween(900)) togetherWith fadeOut(tween(600)) }, label = "words") { (l, w) ->
        Column(Modifier.widthIn(max = if (compact) 240.dp else 420.dp)) {
            Text(l, fontFamily = Rajdhani, fontWeight = FontWeight.Medium, fontSize = if (compact) 20.sp else 32.sp, color = p.muted)
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(brush = Brush.horizontalGradient(listOf(Accent, Accent2)))) { append(w) }
                },
                fontFamily = Orbitron, fontWeight = FontWeight.Normal,
                fontSize = if (compact) 26.sp else 46.sp, lineHeight = if (compact) 30.sp else 52.sp,
            )
            if (!compact) Text(Fmt.clock(now), fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 18.sp, letterSpacing = 3.sp, color = p.muted)
        }
    }
}

// ───────────── Stacked: bold hours over accent minutes ─────────────

@Composable
fun StackedClock(now: Long, compact: Boolean) {
    val text = Fmt.clock(now)
    val p = LocalPalette.current
    val fs = if (compact) 38.sp else 74.sp
    val (_, _, s) = parts(now)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text(text.take(2), fontFamily = Orbitron, fontWeight = FontWeight.Bold, fontSize = fs, lineHeight = fs, color = p.text)
            Text(
                text.drop(3).take(2),
                style = TextStyle(brush = Brush.verticalGradient(listOf(Accent2, Accent)), fontFamily = Orbitron, fontWeight = FontWeight.Bold, fontSize = fs, lineHeight = fs),
            )
        }
        if (!compact) {
            Spacer(Modifier.width(14.dp))
            // Seconds as a slim vertical gauge
            Canvas(Modifier.size(width = 6.dp, height = 130.dp)) {
                val x = size.width / 2
                drawLine(p.track, Offset(x, 0f), Offset(x, size.height), strokeWidth = size.width, cap = StrokeCap.Round)
                val f = s / 59f
                drawLine(Accent, Offset(x, size.height), Offset(x, size.height * (1 - f)), strokeWidth = size.width, cap = StrokeCap.Round)
            }
        }
    }
}
