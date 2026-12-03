package com.baleno.phonelink

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Panel = Color(0xFF12161D)
private val Blue = Color(0xFF4FC3F7)
private val Dim = Color(0xFF8A93A3)

/** Car alerts: sign in once, choose which alerts you want. */
@SuppressLint("BatteryLife")
@Composable
fun AlertsTab() {
    val context = LocalContext.current
    val st by CarAlerts.state.collectAsState()
    val scope = rememberCoroutineScope()
    val p = remember { CarAlerts.prefs(context) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { CarAlerts.load(context) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val unrestricted = remember(refresh) {
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
    val canNotify = remember(refresh) {
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Car alerts", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        Text("A notification when your Baleno starts moving without you, when it's parked, and when fuel runs low. Uses Baleno Cloud, so the head unit must be signed in too.", color = Dim)

        Box {
            if (st.email == null) {
                Text("Sign in with your Baleno Cloud account", color = Color.White, fontWeight = FontWeight.Medium)
                OutlinedTextField(email, { email = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Email", color = Dim) }, shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                OutlinedTextField(password, { password = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Password", color = Dim) }, shape = RoundedCornerShape(12.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                Btn(if (st.busy) "Signing in…" else "Turn on car alerts", enabled = !st.busy && email.isNotBlank() && password.length >= 6) {
                    if (!canNotify && Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { CarAlerts.signIn(context, email, password) }
                        if (ok) password = ""
                    }
                }
            } else {
                Text("On for ${st.email}", color = Color.White, fontWeight = FontWeight.Medium)
                if (st.lastCheck > 0) {
                    Text("Last checked " + android.text.format.DateUtils.getRelativeTimeSpanString(st.lastCheck), color = Dim, fontSize = 14.sp)
                }
                Toggle("Car started moving", "Skipped while your phone is connected to the car", p.getBoolean("alertMoved", true)) { p.edit().putBoolean("alertMoved", it).apply() }
                Toggle("Car parked", "With the trip distance", p.getBoolean("alertParked", true)) { p.edit().putBoolean("alertParked", it).apply() }
                Toggle("Low fuel", "Below ${CarAlerts.LOW_RANGE_KM.toInt()} km of range, at most twice a day", p.getBoolean("alertFuel", true)) { p.edit().putBoolean("alertFuel", it).apply() }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Btn("Test alert") { CarAlerts.test(context) }
                    Btn("Turn off", primary = false) { CarAlerts.signOut(context) }
                }
            }
            st.message?.let { Text(it, color = Dim, fontSize = 14.sp) }
        }

        if (!canNotify) {
            Box {
                Text("Notifications are blocked", color = Color.White, fontWeight = FontWeight.Medium)
                Text("Alerts can't show until you allow notifications for Phone Link.", color = Dim, fontSize = 14.sp)
                Btn("Allow notifications") {
                    if (Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        if (!unrestricted) {
            Box {
                Text("Keep checking when the phone is idle", color = Color.White, fontWeight = FontWeight.Medium)
                Text("Android's battery saver can pause the checks when the phone sits still, which is exactly when the car might move without you. Allow Phone Link to run unrestricted.", color = Dim, fontSize = 14.sp)
                Btn("Allow") {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
                    }
                }
            }
        }
    }
}

@Composable
private fun Box(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
private fun Toggle(title: String, sub: String, initial: Boolean, onChange: (Boolean) -> Unit) {
    var on by remember { mutableStateOf(initial) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White)
            Text(sub, color = Dim, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = on, onCheckedChange = { on = it; onChange(it) })
    }
}

@Composable
private fun Btn(text: String, enabled: Boolean = true, primary: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(12.dp),
        colors = if (primary) ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color(0xFF00222E))
        else ButtonDefaults.buttonColors(containerColor = Color(0xFF1E2630), contentColor = Color.White),
    ) { Text(text) }
}
