package com.baleno.companion.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.media.MediaBrowserService
import android.util.Log

/**
 * "Player link": connects to music apps' MediaBrowserService (the same door Android Auto uses).
 * Needs no permission, so it works in the Standard edition too. Apps that only allow approved
 * callers (e.g. some streaming apps) refuse; head-unit music / Bluetooth apps often accept.
 *
 * Only probes while music is playing and no other source knows the song, one app at a time,
 * and backs off after a full unsuccessful pass so it doesn't keep waking other apps.
 */
object BrowserMeta {
    private const val TAG = "BrowserMeta"
    private const val RETRY_MS = 30_000L
    private const val BACKOFF_MS = 10 * 60_000L
    private const val CONNECT_TIMEOUT_MS = 3_000L

    private val handler = Handler(Looper.getMainLooper())
    private var probing = false
    private var nextAllowedAt = 0L
    private var lastGood: ComponentName? = null
    private var browser: MediaBrowser? = null
    private var controller: MediaController? = null
    private var appContext: Context? = null

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() = drop()
    }

    /** Call regularly while music plays without song info (main thread). */
    fun maybeProbe(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (probing || now < nextAllowedAt) return
        if (controller?.playbackState?.state == PlaybackState.STATE_PLAYING) return
        val ctx = context.applicationContext
        appContext = ctx
        probing = true
        nextAllowedAt = now + RETRY_MS
        val services = runCatching {
            ctx.packageManager.queryIntentServices(Intent(MediaBrowserService.SERVICE_INTERFACE), 0)
        }.getOrDefault(emptyList())
            .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
            .filter { it.packageName != ctx.packageName }
            .sortedByDescending { it == lastGood }   // try the last app that worked first
            .toMutableList()
        Log.i(TAG, "Probing ${services.size} media apps")
        probeNext(ctx, services)
    }

    private fun probeNext(ctx: Context, queue: MutableList<ComponentName>) {
        val comp = queue.removeFirstOrNull()
        if (comp == null) {
            probing = false
            if (controller == null) nextAllowedAt = SystemClock.elapsedRealtime() + BACKOFF_MS
            return
        }
        var candidate: MediaBrowser? = null
        var finished = false
        fun moveOn() {
            if (finished) return
            finished = true
            runCatching { candidate?.disconnect() }
            probeNext(ctx, queue)
        }
        val timeout = Runnable { moveOn() }
        val created = MediaBrowser(ctx, comp, object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() {
                handler.removeCallbacks(timeout)
                val b = candidate ?: return moveOn()
                val c = runCatching { MediaController(ctx, b.sessionToken) }.getOrNull()
                if (c != null && c.playbackState?.state == PlaybackState.STATE_PLAYING && c.metadata != null) {
                    finished = true
                    probing = false
                    adopt(b, c, comp)
                } else {
                    moveOn()
                }
            }

            override fun onConnectionFailed() {
                handler.removeCallbacks(timeout)
                moveOn()
            }
        }, null)
        candidate = created
        handler.postDelayed(timeout, CONNECT_TIMEOUT_MS)
        try {
            created.connect()
        } catch (e: Exception) {
            handler.removeCallbacks(timeout)
            moveOn()
        }
    }

    private fun adopt(b: MediaBrowser, c: MediaController, comp: ComponentName) {
        drop()
        browser = b
        controller = c
        lastGood = comp
        c.registerCallback(callback, handler)
        NowPlaying.browserController = c
        Log.i(TAG, "Linked to ${comp.packageName}")
        publish()
    }

    private fun publish() {
        val ctx = appContext ?: return
        val c = controller ?: return
        NowPlaying.browserTrack.value = NowPlaying.trackOf(ctx, c)
    }

    private fun drop() {
        controller?.unregisterCallback(callback)
        runCatching { browser?.disconnect() }
        controller = null
        browser = null
        NowPlaying.browserController = null
        NowPlaying.browserTrack.value = null
    }
}
