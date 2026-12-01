package com.baleno.phonelink

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import org.json.JSONObject

private val Bg = Color(0xFF07090D)
private val CardColor = Color(0xFF12161D)
private val Accent = Color(0xFFFF5A3C)
private val Muted = Color(0xFF8A93A3)
private val Good = Color(0xFF22C38E)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = CardColor)) { Screen() }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun Screen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { Link.prefs(context) }
    val state by Link.state.collectAsState()
    val connected by Link.connected.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }

    val hasAccess = remember(refresh) { NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName) }
    val btGranted = remember(refresh) {
        Build.VERSION.SDK_INT < 31 || ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }
    var device by remember { mutableStateOf(prefs.getString("device", null)) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("enabled", true)) }
    val askPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }

    Column(
        Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Baleno Phone Link", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        Text("Shows your phone's notifications on the car screen, over the Bluetooth link you already use for calls and music.", color = Muted)

        var paused by remember { mutableStateOf(prefs.getBoolean("paused", false)) }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(if (connected) Good else Muted))
                Spacer(Modifier.width(10.dp))
                Text(if (paused) "Disconnected" else state, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            }
            if (device != null) {
                if (!paused) {
                    ActionButton("Disconnect") {
                        paused = true
                        prefs.edit().putBoolean("paused", true).apply()
                        context.startService(Intent(context, LinkService::class.java).setAction(LinkService.ACTION_STOP))
                    }
                } else {
                    ActionButton("Connect") {
                        paused = false
                        prefs.edit().putBoolean("paused", false).apply()
                        LinkService.start(context)
                    }
                }
                Text(
                    "Forget this car", color = Accent, fontSize = 14.sp,
                    modifier = Modifier.clickable {
                        context.startService(Intent(context, LinkService::class.java).setAction(LinkService.ACTION_STOP))
                        prefs.edit().remove("device").putBoolean("paused", false).apply()
                        device = null
                        paused = false
                    }.padding(vertical = 4.dp),
                )
            }
        }

        Step(1, "Allow notification access", done = hasAccess) {
            ActionButton(if (hasAccess) "Notification access settings" else "Allow access") {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            Text("Android 13+: if the switch is greyed out, open App info → ⋮ → Allow restricted settings first.", color = Muted, fontSize = 13.sp)
        }

        Step(2, "Allow Bluetooth and notifications", done = btGranted) {
            if (!btGranted || Build.VERSION.SDK_INT >= 33) {
                ActionButton("Allow") {
                    val list = buildList {
                        if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    if (list.isNotEmpty()) askPerms.launch(list.toTypedArray())
                }
            }
        }

        Step(3, "Pick your car's head unit", done = device != null) {
            val bonded = remember(refresh, btGranted) {
                if (!btGranted) emptyList()
                else runCatching {
                    (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.bondedDevices
                        ?.map { it.address to (it.name ?: it.address) }?.sortedBy { it.second }
                }.getOrNull().orEmpty()
            }
            if (bonded.isEmpty()) {
                Text("No paired devices yet. Pair the phone with the car's Bluetooth first (as for calls), then come back.", color = Muted)
            }
            bonded.forEach { (addr, name) ->
                val selected = addr == device
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(if (selected) Accent.copy(alpha = 0.18f) else Color(0x14FFFFFF))
                        .clickable {
                            device = addr
                            prefs.edit().putString("device", addr).putBoolean("paused", false).apply()
                            LinkService.start(context)
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, color = Color.White, modifier = Modifier.weight(1f))
                    if (selected) Text("Selected", color = Accent, fontSize = 13.sp)
                }
            }
        }

        val extrasGranted = remember(refresh) {
            listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALENDAR).all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        }
        Step(4, "Optional: contacts and calendar", done = extrasGranted) {
            Text("Lets you say \"call Mom\" in the car and shows your next event on its Home screen.", color = Muted, fontSize = 13.sp)
            if (!extrasGranted) {
                ActionButton("Allow") {
                    askPerms.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALENDAR))
                }
            }
        }

        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Forward notifications", color = Color.White)
                    Text("Turn off to pause without unpairing.", color = Muted, fontSize = 13.sp)
                }
                Switch(checked = enabled, onCheckedChange = { v ->
                    enabled = v
                    prefs.edit().putBoolean("enabled", v).apply()
                })
            }
        }

        ActionButton("Send a test notification to the car", enabled = connected) {
            Link.send(
                JSONObject().put("t", "post").put("id", "test-" + System.currentTimeMillis())
                    .put("pkg", context.packageName).put("app", "Phone Link").put("title", "Test")
                    .put("text", "Hello from your phone").put("time", System.currentTimeMillis()).put("reply", false)
            )
        }

        Text(
            "Privacy: notifications go only to your car over Bluetooth. Nothing is stored, uploaded or shared. " +
                "On the head unit, Baleno Companion v2 must be running (it starts with the car).",
            color = Muted, fontSize = 13.sp,
        )
    }

    // Keep the link running whenever a car is chosen.
    androidx.compose.runtime.LaunchedEffect(device, btGranted) {
        if (device != null && btGranted && !prefs.getBoolean("paused", false)) LinkService.start(context)
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CardColor).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        content()
    }
}

@Composable
private fun Step(n: Int, title: String, done: Boolean, content: @Composable () -> Unit) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(if (done) Good else Accent), contentAlignment = Alignment.Center) {
                Text(if (done) "✓" else n.toString(), color = Color(0xFF07090D), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(2.dp))
        content()
    }
}

@Composable
private fun ActionButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF160805)),
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}
