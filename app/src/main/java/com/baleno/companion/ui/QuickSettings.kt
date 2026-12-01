package com.baleno.companion.ui

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.baleno.companion.ui.theme.AccentBrush
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.OnAccent

/** Driver shortcuts to the head unit's Wi-Fi, Bluetooth, Display and Sound settings. */
@android.annotation.SuppressLint("MissingPermission")
@Composable
fun QuickSettingsBoard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tick by rememberNow(3_000)
    val wifiOn = remember(tick) {
        runCatching { (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).isWifiEnabled }.getOrNull()
    }
    val btOn = remember(tick) {
        @Suppress("DEPRECATION", "MissingPermission")
        runCatching { BluetoothAdapter.getDefaultAdapter()?.isEnabled }.getOrNull()
    }
    Panel(modifier, padding = 12.dp) {
        BoardLabel("QUICK SETTINGS")
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile(
                if (wifiOn == false) Icons.Filled.WifiOff else Icons.Filled.Wifi, "Wi-Fi", onOff(wifiOn), wifiOn == true, Modifier.weight(1f),
            ) { openSetting(context, Settings.ACTION_WIFI_SETTINGS) }
            QuickTile(
                if (btOn == false) Icons.Filled.BluetoothDisabled else Icons.Filled.Bluetooth, "Bluetooth", onOff(btOn), btOn == true, Modifier.weight(1f),
            ) { openSetting(context, Settings.ACTION_BLUETOOTH_SETTINGS) }
            QuickTile(Icons.Filled.BrightnessMedium, "Display", "Brightness", false, Modifier.weight(1f)) {
                openSetting(context, Settings.ACTION_DISPLAY_SETTINGS)
            }
            @Suppress("DEPRECATION")
            QuickTile(Icons.Filled.VolumeUp, "Sound", "Volume & EQ", false, Modifier.weight(1f)) {
                openSetting(context, Settings.ACTION_SOUND_SETTINGS)
            }
        }
    }
}

private fun onOff(v: Boolean?) = when (v) { true -> "On"; false -> "Off"; null -> "Settings" }

@Composable
private fun QuickTile(icon: ImageVector, label: String, status: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier.pressable(onClick).clip(RoundedCornerShape(16.dp)).background(p.chip)
            .border(1.dp, GlassBorder, RoundedCornerShape(16.dp)).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).then(if (active) Modifier.background(AccentBrush) else Modifier.background(p.chip)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = if (active) OnAccent else p.text, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        Text(status, style = MaterialTheme.typography.labelMedium, color = Muted, maxLines = 1)
    }
}

/** Opens a system settings screen; falls back to the main Settings app on units that lack it. */
private fun openSetting(context: Context, action: String) {
    val ok = runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    if (!ok) {
        val fallback = runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!fallback) Toast.makeText(context, "This head unit doesn't allow opening that setting", Toast.LENGTH_LONG).show()
    }
}
