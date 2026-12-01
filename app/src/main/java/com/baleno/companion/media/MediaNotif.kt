package com.baleno.companion.media

import android.app.Notification
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.BundleCompat

/**
 * Full edition: song info from music apps' notifications. Covers players whose media session
 * isn't listed as "active" (common on head-unit Bluetooth / music apps).
 */
object MediaNotif {
    private val handler = Handler(Looper.getMainLooper())
    private var pkg: String? = null
    private var controller: MediaController? = null
    private var appContext: Context? = null

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: android.media.MediaMetadata?) = publishController()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publishController()
        override fun onSessionDestroyed() = clear()
    }

    fun onPosted(context: Context, sbn: StatusBarNotification) {
        if (sbn.packageName == context.packageName) return
        val n = sbn.notification
        val ex = n.extras
        val token = BundleCompat.getParcelable(ex, Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        val isMedia = token != null || n.category == Notification.CATEGORY_TRANSPORT
        if (!isMedia) return
        appContext = context.applicationContext

        if (token != null) {
            val c = runCatching { MediaController(context.applicationContext, token) }.getOrNull() ?: return
            if (c.sessionToken != controller?.sessionToken) {
                controller?.unregisterCallback(callback)
                controller = c
                c.registerCallback(callback, handler)
                NowPlaying.notificationController = c
            }
            pkg = sbn.packageName
            publishController()
            return
        }

        // No session token: use the notification's text and picture.
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        if (title.isBlank()) return
        val artist = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val art = runCatching { n.getLargeIcon()?.loadDrawable(context)?.toBitmap() }.getOrNull()
        pkg = sbn.packageName
        NowPlaying.notificationTrack.value = Track(
            title = title,
            artist = artist,
            appName = NowPlaying.appLabel(context, sbn.packageName),
            packageName = sbn.packageName,
            art = art?.let { NowPlaying.art(it) },
            playing = true,
            positionMs = -1L,
            durationMs = 0L,
            positionAt = SystemClock.elapsedRealtime(),
            speed = 1f,
        )
    }

    fun onRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName == pkg) clear()
    }

    private fun publishController() {
        val ctx = appContext ?: return
        val c = controller ?: return
        NowPlaying.notificationTrack.value = NowPlaying.trackOf(ctx, c)
    }

    fun clear() {
        controller?.unregisterCallback(callback)
        controller = null
        pkg = null
        NowPlaying.notificationController = null
        NowPlaying.notificationTrack.value = null
    }
}
