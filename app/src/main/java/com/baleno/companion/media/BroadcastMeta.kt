package com.baleno.companion.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Song info without any special permission: many players announce track changes with public
 * "metachanged" broadcasts (Spotify needs Settings → "Device broadcast status" switched on).
 * No album art this way. Used by the Standard edition and as a fallback in Full.
 */
object BroadcastMeta {
    private val actions = listOf(
        "com.android.music.metachanged", "com.android.music.playstatechanged",
        "com.spotify.music.metadatachanged", "com.spotify.music.playbackstatechanged",
        "com.sec.android.app.music.metachanged", "com.samsung.sec.android.MusicPlayer.metachanged",
        "com.miui.player.metachanged", "com.htc.music.metachanged", "com.sonyericsson.music.metachanged",
        "com.amazon.mp3.metachanged", "com.real.IMP.metachanged", "com.andrew.apollo.metachanged",
        "fm.last.android.metachanged", "com.rdio.android.metachanged", "com.nullsoft.winamp.metachanged",
        "com.maxmpz.audioplayer.STATUS_CHANGED", "com.jrtstudio.music.metachanged",
    )

    private var registered = false
    private var last: Track? = null

    /** The most recent raw broadcast (action and extra keys), for the CarPlay check. */
    @Volatile var lastRaw: String? = null

    fun register(context: Context) {
        if (registered) return
        try {
            val filter = IntentFilter().apply { actions.forEach { addAction(it) } }
            ContextCompat.registerReceiver(context.applicationContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            registered = true
        } catch (e: Exception) {
            Log.w("BroadcastMeta", "register failed", e)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(context: Context, intent: Intent) {
            val ex = intent.extras ?: return
            val action = intent.action ?: return
            lastRaw = "$action · " + ex.keySet().joinToString { k -> "$k=\"${ex.get(k)}\"" }.take(400)
            val title = (ex.get("track") ?: ex.get("title") ?: ex.get("trackName"))?.toString()
            val artist = ex.get("artist")?.toString().orEmpty()
            val playing = when {
                ex.containsKey("playing") -> ex.getBoolean("playing")
                ex.containsKey("isPlaying") -> ex.getBoolean("isPlaying")
                else -> last?.playing ?: true
            }
            val rawDuration = ((ex.get("duration") ?: ex.get("length")) as? Number)?.toLong() ?: 0L
            // Some players (incl. older Spotify builds) report the length in seconds.
            val duration = if (rawDuration in 1..3_600) rawDuration * 1000 else rawDuration
            val position = ((ex.get("position") ?: ex.get("playbackPosition")) as? Number)?.toLong() ?: -1L
            val pkg = action.substringBeforeLast('.')
            val appName = runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrNull() ?: prettyName(pkg)

            val base = last
            val track = Track(
                title = title?.takeIf { it.isNotBlank() } ?: base?.title ?: return,
                artist = if (title != null) artist else base?.artist.orEmpty(),
                appName = appName,
                packageName = pkg,
                art = null,
                playing = playing,
                positionMs = position,
                durationMs = if (duration > 0) duration else base?.durationMs ?: 0L,
                positionAt = SystemClock.elapsedRealtime(),
                speed = 1f,
            )
            last = track
            NowPlaying.broadcastTrack.value = track
        }
    }

    private fun prettyName(pkg: String): String = when {
        "spotify" in pkg -> "Spotify"
        "samsung" in pkg || "sec.android" in pkg -> "Samsung Music"
        "miui" in pkg -> "Mi Music"
        "amazon" in pkg -> "Amazon Music"
        else -> "Music"
    }
}
