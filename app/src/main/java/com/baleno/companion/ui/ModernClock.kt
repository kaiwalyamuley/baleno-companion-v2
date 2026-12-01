package com.baleno.companion.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BalenoApp
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Accent2
import com.baleno.companion.ui.theme.AccentBrush
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.util.Fmt

/** Clock chosen in Settings: "modern" (default) or "flip". */
@Composable
fun DashboardClock(now: Long, compact: Boolean) {
    val style by BalenoApp.repo.settings.collectAsState()
    when (style.clockStyle) {
        "flip" -> if (compact) FlipClock(now, digitWidth = 44.dp, digitHeight = 62.dp, fontSize = 36.sp)
        else FlipClock(now, digitWidth = 58.dp, digitHeight = 82.dp, fontSize = 48.sp)
        "analog" -> AnalogClock(now, compact)
        "rings" -> RingsClock(now, compact)
        "neon" -> NeonClock(now, compact)
        "words" -> WordsClock(now, compact)
        "stacked" -> StackedClock(now, compact)
        else -> ModernClock(now, if (compact) 58.sp else 84.sp)
    }
}

/**
 * Large thin numerals: hours in white, minutes in the accent gradient. Each digit rolls up when
 * it changes, the colon breathes, and a fine line underneath fills over each minute.
 */
@Composable
fun ModernClock(now: Long, size: TextUnit) {
    val p = LocalPalette.current
    val text = Fmt.clock(now)
    val hh = text.take(2)
    val mm = text.drop(3).take(2)
    val colon by animateFloatAsState(if ((now / 1000) % 2 == 0L) 0.9f else 0.25f, tween(600), label = "colon")
    val minuteBrush = Brush.verticalGradient(listOf(Accent2, Accent))

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RollingDigits(hh, size, TextStyle(color = p.text, fontWeight = FontWeight.Thin, fontSize = size))
            Column(Modifier.padding(horizontal = (size.value * 0.06f).dp).alpha(colon)) {
                val dot = (size.value * 0.07f).dp
                Box(Modifier.width(dot).height(dot).clip(CircleShape).background(p.text))
                Spacer(Modifier.height((size.value * 0.22f).dp))
                Box(Modifier.width(dot).height(dot).clip(CircleShape).background(p.text))
            }
            RollingDigits(mm, size, TextStyle(brush = minuteBrush, fontWeight = FontWeight.Light, fontSize = size))
        }
        SecondsLine(now, Modifier.width((size.value * 2.5f).dp).height(3.dp).padding(start = 4.dp))
    }
}

@Composable
private fun RollingDigits(value: String, size: TextUnit, style: TextStyle) {
    Row {
        value.forEachIndexed { i, ch ->
            AnimatedContent(
                targetState = ch,
                transitionSpec = {
                    (slideInVertically(tween(500, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(500))) togetherWith
                        (slideOutVertically(tween(500, easing = FastOutSlowInEasing)) { -it } + fadeOut(tween(300))) using
                        SizeTransform(clip = true)
                },
                label = "digit$i",
            ) { c ->
                Text(
                    c.toString(),
                    style = style,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width((size.value * 0.6f).dp),
                )
            }
        }
    }
}

/** Fills left to right over the current minute; snaps back at :00. */
@Composable
private fun SecondsLine(now: Long, modifier: Modifier) {
    val p = LocalPalette.current
    val seconds = ((now / 1000) % 60).toInt()
    val fill = remember { Animatable(seconds / 60f) }
    LaunchedEffect(seconds) {
        val target = seconds / 60f
        if (target < fill.value) fill.snapTo(0f)
        fill.animateTo(target, tween(950, easing = LinearEasing))
    }
    Box(modifier.clip(CircleShape).background(p.track)) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fill.value.coerceIn(0f, 1f))
                .clip(CircleShape)
                .background(AccentBrush)
        )
    }
}
