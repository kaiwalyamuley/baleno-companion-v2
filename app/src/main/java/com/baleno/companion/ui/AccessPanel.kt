package com.baleno.companion.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.baleno.companion.BuildConfig
import com.baleno.companion.media.NowPlaying
import com.baleno.companion.ui.theme.Good
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Warn
import com.baleno.companion.util.Perms

/**
 * "Permissions & access" (as in v1): notification access with the greyed-out-switch help,
 * App info, location "all the time" and battery. Shown in Settings and on the Phone tab.
 */
@Composable
fun AccessPanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val access by NowPlaying.hasAccess.collectAsState()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { NowPlaying.start(context) }
    val tick by rememberNow(3_000)
    val background = remember(tick) { Perms.hasBackgroundLocation(context) }
    val lowRam = remember {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
    }

    Panel(modifier, padding = 16.dp, spacing = 8.dp) {
        BoardLabel("PERMISSIONS & ACCESS")
        StatusLine(
            "Notification access",
            when {
                !BuildConfig.MEDIA_ACCESS -> "Full edition only"
                access -> "Allowed"
                else -> "Not allowed"
            },
            ok = access || !BuildConfig.MEDIA_ACCESS,
        )
        if (Build.VERSION.SDK_INT >= 29) StatusLine("Location all the time", if (background) "Granted" else "Missing", background)
        val canReturn = remember(tick) { canReturnFromBackground(context) }
        StatusLine("Return to dashboard after music", if (canReturn) "Allowed" else "Not allowed", canReturn)
        if (!canReturn) ReturnPermissionButton(Modifier.fillMaxWidth())

        if (BuildConfig.MEDIA_ACCESS) {
            PillButton(if (access) "Notification access settings" else "Allow notification access", primary = !access, modifier = Modifier.fillMaxWidth()) {
                openNotificationAccess(context)
            }
            if (!access) {
                Text(
                    if (lowRam) "Switch greyed out? This head unit runs Android in low-memory mode, which locks the switch for every app. " +
                        "Grant it once from a computer with ADB (steps on the download page)."
                    else "Switch greyed out? Tap App info → ⋮ (top right) → \"Allow restricted settings\", then try again.",
                    style = MaterialTheme.typography.labelMedium, color = Warn,
                )
            }
        } else {
            Text(
                "Standard edition: song names come only from players that share them. For every player and Google Maps turns, install the Full edition.",
                style = MaterialTheme.typography.labelMedium, color = Muted,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("App info", modifier = Modifier.weight(1f)) {
                openSystem(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
            }
            PillButton("Battery", modifier = Modifier.weight(1f)) { openBattery(context) }
        }
        Text("Android ${Build.VERSION.RELEASE} · low-memory mode: ${if (lowRam) "yes" else "no"}", style = MaterialTheme.typography.labelMedium, color = Muted)
    }
}

@Composable
private fun StatusLine(label: String, value: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (ok) Good else Warn))
        Spacer(Modifier.width(10.dp))
        Text(label, modifier = Modifier.weight(1f))
        Text(value, color = if (ok) Good else Warn, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Opens Android's "Display over other apps" page for Baleno. With it, Baleno can always come back
 * to the dashboard after starting a song in YouTube Music or Spotify.
 */
@Composable
fun ReturnPermissionButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    PillButton("Allow returning to dashboard", primary = true, modifier = modifier) {
        val specific = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(specific.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure {
            openSystem(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }
        Toast.makeText(context, "Turn on \"Allow display over other apps\" for Baleno Companion, then press Back", Toast.LENGTH_LONG).show()
    }
}

/** Shown on the Media tab when Baleno can't come back by itself after starting a song. */
@Composable
fun ReturnPermissionHint(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tick by rememberNow(3_000)
    val musicReturn = com.baleno.companion.BalenoApp.repo.settings.collectAsState().value.musicReturn
    val ok = remember(tick) { canReturnFromBackground(context) }
    if (!musicReturn || ok) return
    Panel(modifier, padding = 14.dp, spacing = 8.dp) {
        Text("To come back here after a song starts, allow Baleno to \"display over other apps\".", style = MaterialTheme.typography.labelLarge)
        ReturnPermissionButton(Modifier.fillMaxWidth())
    }
}

/** Asks Android not to stop trip logging to save battery. */
@android.annotation.SuppressLint("BatteryLife")
private fun openBattery(context: Context) =
    openSystem(context, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))

private fun openSystem(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(context, "This head unit doesn't have that settings screen", Toast.LENGTH_LONG).show() }
}
