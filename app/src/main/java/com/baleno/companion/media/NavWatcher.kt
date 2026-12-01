package com.baleno.companion.media

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow

/** Next manoeuvre from a navigation app's ongoing notification (e.g. Google Maps turn-by-turn). */
data class NavInstruction(
    val distance: String,       // e.g. "250 m"
    val instruction: String,    // e.g. "Turn left onto MG Road"
    val eta: String,            // e.g. "12 min · 5.3 km · 10:45 ETA"
    val appName: String,
    val arrow: ImageBitmap?,
    val open: PendingIntent?,
    val key: String,
)

object NavWatcher {
    private val navApps = mapOf(
        "com.google.android.apps.maps" to "Google Maps",
        "com.waze" to "Waze",
        "com.mmi.maps" to "Mappls",
        "com.here.app.maps" to "HERE WeGo",
        "net.osmand" to "OsmAnd",
        "net.osmand.plus" to "OsmAnd+",
        "com.sygic.aura" to "Sygic",
    )

    val instruction = MutableStateFlow<NavInstruction?>(null)

    fun onPosted(context: Context, sbn: StatusBarNotification) {
        val appName = navApps[sbn.packageName] ?: return
        val n = sbn.notification
        val isNav = n.category == Notification.CATEGORY_NAVIGATION || sbn.isOngoing
        if (!isNav) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val sub = ex.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val arrow = runCatching {
            n.getLargeIcon()?.loadDrawable(context)?.toBitmap(160, 160)?.asImageBitmap()
        }.getOrNull()
        instruction.value = NavInstruction(
            distance = title,
            instruction = text,
            eta = sub,
            appName = appName,
            arrow = arrow,
            open = n.contentIntent,
            key = sbn.key,
        )
    }

    fun onRemoved(sbn: StatusBarNotification) {
        if (instruction.value?.key == sbn.key) instruction.value = null
    }

    fun clear() {
        instruction.value = null
    }
}
