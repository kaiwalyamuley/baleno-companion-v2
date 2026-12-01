package com.baleno.companion.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.WeakHashMap

data class Track(
    val title: String,
    val artist: String,
    val appName: String,
    val packageName: String,
    val art: ImageBitmap?,
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    /** SystemClock.elapsedRealtime() when [positionMs] was measured. */
    val positionAt: Long,
    val speed: Float,
) {
    fun currentPositionMs(nowElapsed: Long = SystemClock.elapsedRealtime()): Long {
        if (!playing || positionMs < 0) return positionMs.coerceAtLeast(0)
        val p = positionMs + ((nowElapsed - positionAt) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p
    }
}

/**
 * What's playing, from the best source available:
 *  1. media sessions (Full edition + notification access),
 *  2. a player's media notification (Full),
 *  3. a direct "player link" to the app's media browser service (both editions, no permission),
 *  4. public "metachanged" broadcasts (both editions, no art).
 */
object NowPlaying {
    private const val TAG = "NowPlaying"

    val track = MutableStateFlow<Track?>(null)              // 1
    val notificationTrack = MutableStateFlow<Track?>(null)  // 2
    val browserTrack = MutableStateFlow<Track?>(null)       // 3
    val broadcastTrack = MutableStateFlow<Track?>(null)     // 4
    val hasAccess = MutableStateFlow(false)

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var manager: MediaSessionManager? = null
    private var controller: MediaController? = null
    internal var notificationController: MediaController? = null
    internal var browserController: MediaController? = null
    private val artCache = WeakHashMap<Bitmap, ImageBitmap>()

    /** Best controller for play/pause/next. Null → fall back to media keys. */
    private val target: MediaController?
        get() = controller ?: notificationController ?: browserController

    val hasController: Boolean get() = target != null

    /** A controller for a specific music app (to play a search in the background), if we have one. */
    fun controllerFor(pkg: String): MediaController? =
        listOfNotNull(controller, notificationController, browserController).firstOrNull { it.packageName == pkg }

    /** Any active media controller, e.g. to start playback hands-free. */
    fun anyController(): MediaController? = target

    /** For the Settings screen: where the song info currently comes from. */
    fun sourceName(): String = when {
        track.value != null -> "Media session"
        notificationTrack.value != null -> "Music notification"
        browserTrack.value != null -> "Player link (${browserTrack.value?.appName})"
        broadcastTrack.value != null -> "Player broadcast (${broadcastTrack.value?.appName})"
        else -> "None yet"
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            if (state?.state == PlaybackState.STATE_PLAYING) publish() else refresh()
        }
        override fun onSessionDestroyed() = refresh()
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list) }

    fun accessGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** Safe to call often; does nothing extra once connected. */
    fun start(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val granted = accessGranted(ctx)
        hasAccess.value = granted
        if (!granted) return
        if (manager != null) {
            refresh()
            return
        }
        try {
            val m = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val component = ComponentName(ctx, MediaListenerService::class.java)
            m.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
            manager = m
            pick(m.getActiveSessions(component))
        } catch (e: SecurityException) {
            Log.w(TAG, "No notification access yet", e)
            hasAccess.value = false
        } catch (e: Exception) {
            Log.w(TAG, "Media sessions unavailable", e)
        }
    }

    fun refresh() {
        val ctx = appContext ?: return
        val m = manager ?: return
        try {
            pick(m.getActiveSessions(ComponentName(ctx, MediaListenerService::class.java)))
        } catch (e: Exception) {
            Log.w(TAG, "refresh failed", e)
        }
    }

    private fun pick(list: List<MediaController>?) {
        val sessions = list.orEmpty()
        val chosen = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull { it.sessionToken == controller?.sessionToken }
            ?: sessions.firstOrNull()
        if (chosen?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = chosen
            chosen?.registerCallback(callback, handler)
        }
        publish()
    }

    private fun publish() {
        val ctx = appContext
        val c = controller
        track.value = if (ctx != null && c != null) trackOf(ctx, c) else null
    }

    /** Builds a [Track] from any media controller (session, notification or player link). */
    fun trackOf(context: Context, c: MediaController): Track? {
        val md = c.metadata ?: return null
        val ps = c.playbackState
        val title = md.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        if (title.isBlank()) return null
        val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        val bitmap = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        return Track(
            title = title,
            artist = artist,
            appName = appLabel(context, c.packageName),
            packageName = c.packageName,
            art = bitmap?.let { art(it) },
            playing = ps?.state == PlaybackState.STATE_PLAYING,
            positionMs = ps?.position ?: -1L,
            durationMs = md.getLong(MediaMetadata.METADATA_KEY_DURATION),
            positionAt = ps?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
            speed = ps?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
        )
    }

    fun art(bitmap: Bitmap): ImageBitmap? = synchronized(artCache) {
        artCache[bitmap] ?: runCatching { bitmap.asImageBitmap() }.getOrNull()?.also { artCache[bitmap] = it }
    }

    fun appLabel(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull() ?: pkg

    fun playPause() {
        val c = target ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    fun next() { target?.transportControls?.skipToNext() }
    fun previous() { target?.transportControls?.skipToPrevious() }
}
