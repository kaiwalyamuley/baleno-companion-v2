package com.baleno.companion.ui

import android.content.Context
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.baleno.companion.tracking.Live
import kotlinx.coroutines.delay

/**
 * Smart red mode signals, so the screen turns dark and red when it's dark around you, not only after sunset:
 *  - Headlights: many head units switch Android to night mode when the headlight (ILL) wire is live.
 *    We only trust it once we've seen it switch during this run, so a phone-style "always dark" setting
 *    doesn't count. A light sensor, if the head unit has one, also counts.
 *  - Tunnel: the GPS goes silent for a few seconds while you were driving at 25+ km/h.
 * Returns true while any of them says it's dark.
 */
@Composable
fun rememberSmartDark(enabled: Boolean): State<Boolean> {
    val result = remember { mutableStateOf(false) }
    if (!enabled) { result.value = false; return result }
    val context = LocalContext.current

    // ── Headlights via the head unit's night signal ──
    val config = LocalConfiguration.current
    val systemNight = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    var seenDay by remember { mutableStateOf(false) }
    if (!systemNight) seenDay = true
    val headlights = systemNight && seenDay

    // ── Light sensor (few head units have one) ──
    var sensorDark by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val light = sm?.getDefaultSensor(Sensor.TYPE_LIGHT)
        var below = 0L
        var above = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val lux = e.values.firstOrNull() ?: return
                val now = System.currentTimeMillis()
                // Needs 8 s of darkness (or light) in a row, so passing shadows don't flicker it.
                if (lux < 8f) { above = 0; if (below == 0L) below = now; if (now - below > 8_000) sensorDark = true }
                else if (lux > 30f) { below = 0; if (above == 0L) above = now; if (now - above > 8_000) sensorDark = false }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (light != null) sm.registerListener(listener, light, SensorManager.SENSOR_DELAY_NORMAL)
        onDispose { if (light != null) sm.unregisterListener(listener) }
    }

    // ── Tunnel: GPS silent for 4+ s right after driving at 25+ km/h ──
    val live by Live.status.collectAsState()
    var lastFixWall by remember { mutableStateOf(0L) }
    var lastFixKmh by remember { mutableStateOf(0.0) }
    LaunchedEffect(live) {
        if (live.gpsFix) { lastFixWall = System.currentTimeMillis(); lastFixKmh = live.speedKmh }
    }
    var tunnel by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            val silent = System.currentTimeMillis() - lastFixWall
            tunnel = lastFixWall > 0 && lastFixKmh >= 25 && silent in 4_000..5 * 60_000
            delay(1_000)
        }
    }

    result.value = headlights || sensorDark || tunnel
    return result
}
