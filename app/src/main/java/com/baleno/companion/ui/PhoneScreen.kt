package com.baleno.companion.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BalenoApp
import com.baleno.companion.phone.Ancs
import com.baleno.companion.phone.LinkState
import com.baleno.companion.phone.PhoneAnnouncer
import com.baleno.companion.phone.PhoneLink
import com.baleno.companion.phone.PhoneNotif
import com.baleno.companion.ui.theme.Good
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.ui.theme.Warn
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** v2 Phone: connected phone, driving rules and the notification list. */
@Composable
fun PhoneScreen() {
    val repo = BalenoApp.repo
    val s by repo.settings.collectAsState()
    val state by PhoneLink.state.collectAsState()
    val phone by PhoneLink.status.collectAsState()
    val ancs by Ancs.state.collectAsState()
    val notifs by PhoneLink.notifications.collectAsState()
    val context = LocalContext.current

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(
            Modifier.width(330.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Panel(Modifier.fillMaxWidth(), padding = 16.dp, spacing = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinkDot(phone != null)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(phone?.name ?: "No phone connected", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when {
                                phone?.source == "iphone" -> "iPhone · Bluetooth LE"
                                phone != null -> "Phone Link connected · Bluetooth"
                                else -> state.label
                            },
                            style = MaterialTheme.typography.labelLarge, color = if (phone != null) Good else Muted,
                        )
                    }
                }
                // Disconnect / connect the phone (stays disconnected until you tap Connect).
                if (s.phoneLink) {
                    PillButton(if (phone != null) "Disconnect phone" else "Stop listening for phone", modifier = Modifier.fillMaxWidth()) {
                        repo.prefs.update { it.copy(phoneLink = false) }
                        PhoneLink.disconnect()
                        Toast.makeText(context, "Phone disconnected", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    PillButton("Connect phone", primary = true, modifier = Modifier.fillMaxWidth()) {
                        repo.prefs.update { it.copy(phoneLink = true) }
                        PhoneLink.start(context)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(phone?.battery?.let { "$it%" } ?: "—", if (phone?.charging == true) "charging" else "battery", Modifier.weight(1f))
                    StatTile(phone?.network ?: "—", "signal", Modifier.weight(1f))
                    StatTile(notifs.size.toString(), "unread", Modifier.weight(1f))
                }
            }

            Panel(Modifier.fillMaxWidth(), padding = 16.dp, spacing = 6.dp) {
                BoardLabel("WHILE DRIVING")
                ToggleRow("Read messages aloud", s.phoneReadAloud) { v -> repo.prefs.update { it.copy(phoneReadAloud = v) } }
                ToggleRow("Hide message text", s.phoneHideText) { v -> repo.prefs.update { it.copy(phoneHideText = v) } }
                ToggleRow("Calls only (do not disturb)", s.phoneCallsOnly) { v -> repo.prefs.update { it.copy(phoneCallsOnly = v) } }
            }

            AccessPanel(Modifier.fillMaxWidth())

            Panel(Modifier.fillMaxWidth(), padding = 16.dp, spacing = 8.dp) {
                BoardLabel("SET UP")
                Text("Android phone", fontWeight = FontWeight.SemiBold)
                Text(
                    "1. On your phone, open kaiwalyamuley.github.io/baleno-companion and install Baleno Phone Link.\n" +
                        "2. Allow notification access when it asks.\n" +
                        "3. Pick this head unit from your paired Bluetooth devices.",
                    style = MaterialTheme.typography.labelLarge, color = Muted,
                )
                Spacer(Modifier.height(4.dp))
                Text("iPhone", fontWeight = FontWeight.SemiBold)
                Text(ancs.label, style = MaterialTheme.typography.labelLarge, color = if (ancs == Ancs.State.UNSUPPORTED) Warn else Muted)
                if (ancs == Ancs.State.ADVERTISING) {
                    Text("On the iPhone: Settings → Bluetooth → tap the head unit, then allow \"Share System Notifications\".", style = MaterialTheme.typography.labelMedium, color = Muted)
                }
            }
        }

        Panel(Modifier.weight(1f).fillMaxHeight(), padding = 16.dp, spacing = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Notifications", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (notifs.isNotEmpty()) PillButton("Clear all") { PhoneLink.clearAll() }
            }
            if (notifs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (phone != null) Icons.Filled.Bluetooth else Icons.Filled.BluetoothDisabled, contentDescription = null, tint = Muted, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(if (phone != null) "You're all caught up" else "Connect your phone to see notifications here", color = Muted)
                    }
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(notifs, key = { it.id }) { n ->
                        NotifRow(n, quickReply = s.quickReply, onReply = {
                            val ok = PhoneLink.reply(n, s.quickReply)
                            Toast.makeText(context, if (ok) "Reply sent" else "This app doesn't allow quick replies", Toast.LENGTH_SHORT).show()
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkDot(connected: Boolean) {
    val t = rememberInfiniteTransition(label = "ping")
    val ping by t.animateFloat(1f, 2.1f, infiniteRepeatable(tween(1800), RepeatMode.Restart), label = "pingScale")
    val color = if (connected) Good else Muted
    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
        if (connected) Box(Modifier.size(26.dp).scale(ping).clip(CircleShape).background(color.copy(alpha = (2.1f - ping) / 3f)))
        Box(Modifier.size(48.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(if (connected) Icons.Filled.Bluetooth else Icons.Filled.BluetoothDisabled, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(LocalPalette.current.chip).padding(10.dp)) {
        Text(value, fontFamily = Orbitron, fontSize = 20.sp, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Muted, maxLines = 1)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

@Composable
private fun NotifRow(n: PhoneNotif, quickReply: String, onReply: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(LocalPalette.current.chip)
            .pressable { expanded = !expanded }.padding(14.dp).animateContentSize(),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            AppBadge(n.app, n.icon, 44)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row {
                    Text(n.title.ifBlank { n.app }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${n.app} · ${timeFmt.format(Date(n.time))}", style = MaterialTheme.typography.labelMedium, color = Muted)
                }
                Text(n.text, color = Muted, maxLines = if (expanded) 8 else 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Read aloud", primary = !n.isMissedCall) { PhoneAnnouncer.speak(n) }
            if (n.canReply) PillButton("Reply: ${quickReply.take(22)}…") { onReply() }
            // The phone's own buttons, e.g. "Call back" on a missed call.
            NotifActions(n)
            PillButton("Dismiss") { PhoneLink.dismiss(n) }
        }
    }
}

/**
 * New notification slides in from the top for 6 s on any screen. While driving it respects
 * "Calls only" and "Hide message text".
 */
@Composable
fun NotificationToast(modifier: Modifier = Modifier, driving: Boolean, onOpen: () -> Unit) {
    val s by BalenoApp.repo.settings.collectAsState()
    var current by remember { mutableStateOf<PhoneNotif?>(null) }
    var visible by remember { mutableStateOf(false) }
    val drivingNow by androidx.compose.runtime.rememberUpdatedState(driving)
    val callsOnly by androidx.compose.runtime.rememberUpdatedState(s.phoneCallsOnly)
    LaunchedEffect(Unit) {
        PhoneLink.incoming.collect { n ->
            if (n.isIncomingCall) return@collect   // the call card shows it (Answer / Decline)
            if (drivingNow && callsOnly && !PhoneAnnouncer.isCall(n)) return@collect
            current = n
            visible = true
        }
    }
    LaunchedEffect(current, visible) {
        if (visible) { delay(6_000); visible = false }
    }
    AnimatedVisibility(
        visible = visible && current != null,
        enter = slideInVertically { -it * 2 } + fadeIn(),
        exit = slideOutVertically { -it * 2 } + fadeOut(),
        modifier = modifier,
    ) {
        val n = current ?: return@AnimatedVisibility
        val p = LocalPalette.current
        Row(
            Modifier.width(480.dp).clip(RoundedCornerShape(20.dp))
                .background(if (p.dark) Color(0xF0161A22) else Color(0xF0FFFFFF))
                .border(1.dp, p.borderTop, RoundedCornerShape(20.dp))
                .pressable { visible = false; onOpen() }
                .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppBadge(n.app, n.icon, 40)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("${n.title.ifBlank { n.app }} · ${n.app}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!(driving && s.phoneHideText)) Text(n.text, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            PillButton("Read aloud") { PhoneAnnouncer.speak(n, hideText = driving && s.phoneHideText) }
        }
    }
}
