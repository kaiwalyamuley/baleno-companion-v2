package com.baleno.companion.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BalenoApp
import com.baleno.companion.phone.PhoneAnnouncer
import com.baleno.companion.phone.PhoneLink
import com.baleno.companion.phone.PhoneNotif
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Bad
import com.baleno.companion.ui.theme.Good
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.util.CarPhoto
import com.baleno.companion.util.Fmt
import com.baleno.companion.util.Profiles
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun isPositive(label: String) = listOf("answer", "accept", "call back", "callback").any { label.contains(it, true) }
private fun isNegative(label: String) = listOf("decline", "reject", "hang up", "end", "dismiss").any { label.contains(it, true) }

/** Incoming call from the phone (via Phone Link): caller with Answer / Decline, on every screen. */
@Composable
fun CallCard(modifier: Modifier = Modifier) {
    val notifs by PhoneLink.notifications.collectAsState()
    val call = notifs.firstOrNull { it.isIncomingCall }
    AnimatedVisibility(
        visible = call != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier,
    ) {
        val n = call ?: return@AnimatedVisibility
        val ring = rememberInfiniteTransition(label = "ring")
        val pulse by ring.animateFloat(1f, 1.18f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "ringPulse")
        val p = LocalPalette.current
        Row(
            Modifier.width(640.dp).clip(RoundedCornerShape(26.dp))
                .background(if (p.dark) Color(0xF2141A22) else Color(0xF2FFFFFF))
                .border(1.dp, Good.copy(alpha = 0.5f), RoundedCornerShape(26.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.size(64.dp).scale(pulse).clip(CircleShape).background(Good.copy(alpha = 0.22f)))
                Box(Modifier.size(52.dp).clip(CircleShape).background(Good), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Person, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Incoming call", style = MaterialTheme.typography.labelLarge, color = Good)
                Text(n.title.ifBlank { "Unknown caller" }, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (n.text.isNotBlank()) Text(n.text, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (n.actions.isEmpty()) {
                Text("Answer on the phone or steering wheel", color = Muted, style = MaterialTheme.typography.labelMedium)
            }
            n.actions.forEachIndexed { i, label ->
                Spacer(Modifier.width(10.dp))
                CallButton(label, positive = isPositive(label), negative = isNegative(label)) { PhoneLink.action(n, i) }
            }
        }
    }
}

@Composable
private fun CallButton(label: String, positive: Boolean, negative: Boolean, onClick: () -> Unit) {
    val bg = when { positive -> Good; negative -> Bad; else -> LocalPalette.current.chip }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(60.dp).clip(CircleShape).background(bg).pressable(onClick), contentAlignment = Alignment.Center) {
            Icon(if (negative) Icons.Filled.CallEnd else Icons.Filled.Call, contentDescription = label, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = Muted, maxLines = 1)
    }
}

/** Buttons a phone notification offers (Call back, Mark as read…), for the Phone tab. */
@Composable
fun NotifActions(n: PhoneNotif) {
    val context = LocalContext.current
    n.actions.forEachIndexed { i, label ->
        PillButton(label.take(18), primary = n.isMissedCall && isPositive(label)) {
            if (!PhoneLink.action(n, i)) Toast.makeText(context, "Phone not connected", Toast.LENGTH_SHORT).show()
        }
    }
}

/** "You have 3 unread messages, from Mom, Rahul and the bank." with Read all. */
@Composable
fun SummaryCard(modifier: Modifier = Modifier) {
    val summary by PhoneAnnouncer.summary.collectAsState()
    AnimatedVisibility(
        visible = summary != null,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier,
    ) {
        val p = LocalPalette.current
        Row(
            Modifier.width(620.dp).clip(RoundedCornerShape(22.dp))
                .background(if (p.dark) Color(0xF0161A22) else Color(0xF0FFFFFF))
                .border(1.dp, p.borderTop, RoundedCornerShape(22.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(summary.orEmpty(), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2)
            Spacer(Modifier.width(10.dp))
            PillButton("Read all", primary = true) { PhoneAnnouncer.readAll() }
            Spacer(Modifier.width(8.dp))
            PillButton("Later") { PhoneAnnouncer.summary.value = null }
        }
    }
}

/**
 * Tesla-style screensaver after 2 minutes parked without a touch: dim big clock, date and your car.
 * Everything drifts slowly so nothing burns into the screen. Tap to wake.
 */
@Composable
fun Screensaver(onWake: () -> Unit) {
    val context = LocalContext.current
    val settings by BalenoApp.repo.settings.collectAsState()
    val now by rememberNow()
    val photo by produceState<ImageBitmap?>(null, settings.useCarPhoto) {
        value = if (settings.useCarPhoto) CarPhoto.load(context) else null
    }
    val t = rememberInfiniteTransition(label = "saver")
    val dx by t.animateFloat(-40f, 40f, infiniteRepeatable(tween(47_000), RepeatMode.Reverse), label = "dx")
    val dy by t.animateFloat(-24f, 24f, infiniteRepeatable(tween(31_000), RepeatMode.Reverse), label = "dy")
    // Ambient, low brightness while it shows; the previous brightness comes back on wake.
    val activity = context as? android.app.Activity
    androidx.compose.runtime.DisposableEffect(Unit) {
        val w = activity?.window
        val before = w?.attributes?.screenBrightness
        w?.let { it.attributes = it.attributes.apply { screenBrightness = 0.05f } }
        onDispose { if (w != null && before != null) w.attributes = w.attributes.apply { screenBrightness = before } }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).pressable(onWake), contentAlignment = Alignment.Center) {
        AmbientBackground(Accent, intensity = 0.5f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        Column(Modifier.offset(dx.dp, dy.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Fmt.clock(now), fontFamily = Orbitron, fontSize = 120.sp, color = Color.White.copy(alpha = 0.78f))
            Text(
                SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(now)),
                fontSize = 22.sp, color = Color.White.copy(alpha = 0.45f),
            )
            Spacer(Modifier.height(18.dp))
            val ph = photo
            if (ph != null) {
                Image(ph, contentDescription = null, contentScale = ContentScale.Fit, alpha = 0.55f, modifier = Modifier.width(360.dp).height(150.dp))
            } else {
                CarIllustration(Color(settings.carColor).copy(alpha = 0.6f), Modifier.width(360.dp).height(140.dp), headlights = { 0.15f })
            }
        }
    }
}

/** "Who's driving?" after the welcome, when there are two or more driver profiles. */
@Composable
fun ProfilePicker(onDone: () -> Unit) {
    val context = LocalContext.current
    val repo = BalenoApp.repo
    val settings by repo.settings.collectAsState()
    val profiles = Profiles.list(settings)
    LaunchedEffect(Unit) { delay(12_000); onDone() }   // keeps the last driver if nobody taps
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).pressable(onDone), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("Who's driving?", fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                profiles.forEach { pr ->
                    val active = pr.name == settings.activeProfile
                    Column(
                        Modifier.width(150.dp).clip(RoundedCornerShape(22.dp))
                            .background(if (active) Accent.copy(alpha = 0.25f) else Color(0x22FFFFFF))
                            .border(if (active) 2.dp else 0.dp, if (active) Accent else Color.Transparent, RoundedCornerShape(22.dp))
                            .pressable { Profiles.switchTo(context, repo.prefs, pr.name); onDone() }
                            .padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(64.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                            Text(pr.name.take(1).uppercase(), fontSize = 28.sp, color = Color(0xFF160805), fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(pr.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            Text("Tap to choose · keeps ${settings.activeProfile.ifBlank { "the current setup" }} otherwise", color = Color(0xFFA7AFBD))
        }
    }
}
