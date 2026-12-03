package com.baleno.companion.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawWithContent
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Accent2
import com.baleno.companion.ui.theme.AccentBrush
import com.baleno.companion.ui.theme.Violet
import com.baleno.companion.ui.theme.Cyan
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.util.DayNight
import kotlinx.coroutines.delay
import java.util.Calendar

private val PanelShape = RoundedCornerShape(24.dp)
/** Diagonal frosted fill: brighter top-left, clearer bottom-right, so background colour shows through. */
val GlassFill: Brush
    @Composable get() {
        val p = LocalPalette.current
        return Brush.linearGradient(listOf(p.glassTop, p.glassBottom), start = Offset.Zero, end = Offset.Infinite)
    }

/** Light catches the top-left edge and fades into a faint accent tint at the bottom-right. */
val GlassBorder: Brush
    @Composable get() {
        val p = LocalPalette.current
        return Brush.linearGradient(
            listOf(p.borderTop, p.borderBottom, Accent.copy(alpha = 0.30f)),
            start = Offset.Zero, end = Offset.Infinite,
        )
    }

/** Soft diagonal sheen across the top of a glass surface. */
fun Modifier.glassSheen(alpha: Float = 0.10f): Modifier = this.drawWithContent {
    drawContent()
    drawRect(
        Brush.linearGradient(
            0f to Color.White.copy(alpha = alpha),
            0.35f to Color.White.copy(alpha = alpha * 0.25f),
            0.6f to Color.Transparent,
            start = Offset.Zero,
            end = Offset(size.width * 0.8f, size.height),
        )
    )
}

/** Frosted-glass card used across the app. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: Dp = 18.dp,
    spacing: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheen = if (LocalPalette.current.dark) 0.07f else 0.25f
    Column(
        modifier
            .clip(PanelShape)
            .background(GlassFill)
            .glassSheen(sheen)
            .border(1.dp, GlassBorder, PanelShape)
            .padding(padding),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(spacing),
        content = content,
    )
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.Unspecified) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Muted)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Normal, color = valueColor)
    }
}

/** A number that counts smoothly to its new value. */
@Composable
fun AnimatedStat(label: String, value: Double, unit: String, digits: Int, modifier: Modifier = Modifier) {
    val v by animateFloatAsState(value.toFloat(), tween(700, easing = FastOutSlowInEasing), label = "stat")
    Stat(label, "%.${digits}f %s".format(v, unit), modifier)
}

/** Shrinks slightly while pressed — feels physical on a touchscreen. */
@Composable
fun Modifier.pressable(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.93f else 1f, tween(120), label = "press")
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
}

/** Fade + rise in, staggered by [index], when a screen appears. */
@Composable
fun Modifier.entrance(index: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 110L)
        a.animateTo(1f, tween(550, easing = FastOutSlowInEasing))
    }
    return this.graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * 48f
    }
}

@Composable
fun BigButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .pressable(onClick)
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(AccentBrush)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp), tint = com.baleno.companion.ui.theme.OnAccent)
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = com.baleno.companion.ui.theme.OnAccent, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun GradientProgress(fraction: Float, brush: Brush, modifier: Modifier = Modifier) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing), label = "progress")
    Box(modifier.height(6.dp).clip(CircleShape).background(LocalPalette.current.track)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(f).clip(CircleShape).background(brush))
    }
}

/**
 * Glassmorphism backdrop: soft colour orbs drifting on independent slow paths. Radial gradients
 * look pre-blurred, so frosted panels on top pick up their colour. Only the draw phase re-runs.
 */
@Composable
fun AmbientBackground(accent: Color, modifier: Modifier = Modifier, pulse: Boolean = false, intensity: Float = 1f) {
    val t = rememberInfiniteTransition(label = "ambient")
    // Gentle "breathing" while music plays (ambient mode = music).
    val beat by t.animateFloat(0.75f, 1.35f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "beat")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(21_000, easing = LinearEasing), RepeatMode.Reverse), label = "orbA")
    val b by t.animateFloat(0f, 1f, infiniteRepeatable(tween(27_000, easing = LinearEasing), RepeatMode.Reverse), label = "orbB")
    val c by t.animateFloat(0f, 1f, infiniteRepeatable(tween(33_000, easing = LinearEasing), RepeatMode.Reverse), label = "orbC")
    val palette = LocalPalette.current
    Canvas(modifier.fillMaxSize()) {
        drawRect(palette.bg)
        val m = size.minDimension
        fun orb(color: Color, alpha: Float, x: Float, y: Float, r: Float) {
            val center = Offset(size.width * x, size.height * y)
            val a2 = (alpha * palette.glow * intensity).coerceIn(0f, 1f)
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = a2), Color.Transparent), center = center, radius = r), r, center)
        }
        orb(accent, 0.30f * (if (pulse) beat else 1f), 0.10f + 0.25f * a, 0.15f + 0.35f * b, m * 0.85f)
        orb(Accent2, 0.20f, 0.55f + 0.20f * c, 0.05f + 0.25f * a, m * 0.65f)
        orb(Cyan, 0.18f, 0.88f - 0.22f * b, 0.85f - 0.30f * c, m * 0.80f)
        orb(Violet, 0.16f, 0.35f + 0.30f * c, 0.95f - 0.25f * a, m * 0.70f)
    }
}

/** True while any app is playing music (polled every 2 s). */
@Composable
fun rememberMusicActive(): Boolean {
    val context = LocalContext.current
    val am = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
    val tick by rememberNow(2_000)
    return remember(tick) { am.isMusicActive }
}

@Composable
fun NumberField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

@Composable
fun ConfirmDialog(title: String, confirmText: String = "Delete", onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmText) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

fun greeting(now: Long, name: String): String {
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    val part = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    return if (name.isBlank()) part else "$part, ${name.trim()}"
}

fun isNight(now: Long): Boolean = !DayNight.isDay(now)

/** Current time, refreshed every [periodMs]. */
@Composable
fun rememberNow(periodMs: Long = 1_000): State<Long> =
    produceState(System.currentTimeMillis(), periodMs) {
        while (true) {
            value = System.currentTimeMillis()
            delay(periodMs)
        }
    }

/** True while the head unit has internet (e.g. connected to the JioMotive hotspot). */
@Composable
fun rememberOnline(): State<Boolean> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { state.value = true }
            override fun onLost(network: Network) { state.value = cm.activeNetwork != null }
        }
        state.value = cm.activeNetwork != null
        runCatching { cm.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { cm.unregisterNetworkCallback(callback) } }
    }
    return state
}
