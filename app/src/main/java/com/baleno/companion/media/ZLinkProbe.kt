package com.baleno.companion.media

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One-off check of what the head unit's CarPlay app (ZLink and similar) exposes to Android:
 * its package, its media session (song info), and the notifications it posts (route text, if any).
 * Run it while CarPlay is playing music and navigating. Only CarPlay-like apps and media apps are
 * shown in detail; other notifications are listed by app name only.
 */
object ZLinkProbe {
    private val keywords = listOf(
        "zlink", "zjinnova", "carplay", "carlink", "autokit", "easyconn", "carbit", "cplay",
        "airplay", "androidauto", "auto.link", "tlink", "dlink", "phonelink", "mirror",
    )

    private fun suspect(pkg: String, label: String): Boolean {
        val s = (pkg + " " + label).lowercase(Locale.US).replace(" ", "")
        return keywords.any { s.contains(it) }
    }

    fun run(context: Context): String {
        val ctx = context.applicationContext
        val pm = ctx.packageManager
        val out = StringBuilder()
        fun line(s: String = "") { out.append(s).append('\n') }
        fun label(pkg: String) = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

        line("CarPlay / ZLink check · " + SimpleDateFormat("d MMM yyyy HH:mm:ss", Locale.US).format(Date()))
        line("Head unit: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        line()

        // 1. Apps that look like CarPlay / phone-link apps.
        line("== CarPlay-like apps ==")
        val launchers = runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        }.getOrDefault(emptyList())
        val installed = runCatching { pm.getInstalledPackages(0).map { it.packageName } }.getOrDefault(emptyList())
        val candidates = (launchers.map { it.activityInfo.packageName } + installed).distinct()
            .filter { suspect(it, label(it)) }
        val suspects = candidates.toMutableSet()
        if (candidates.isEmpty()) line("None found by name.")
        candidates.forEach { pkg ->
            val ver = runCatching {
                @Suppress("DEPRECATION") pm.getPackageInfo(pkg, 0).versionName
            }.getOrNull()
            val listener = runCatching {
                pm.queryIntentServices(Intent("android.service.notification.NotificationListenerService").setPackage(pkg), 0).isNotEmpty()
            }.getOrDefault(false)
            val browser = runCatching {
                pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService").setPackage(pkg), 0).isNotEmpty()
            }.getOrDefault(false)
            line("• ${label(pkg)}  [$pkg]  v${ver ?: "?"}" +
                (if (browser) "  · media browser" else "") + (if (listener) "  · reads notifications" else ""))
        }
        line()

        // 2. Media sessions.
        line("== Media sessions ==")
        val access = NowPlaying.accessGranted(ctx)
        if (!access) {
            line("Notification access is OFF for Baleno, so media sessions can't be read.")
            line("Turn it on in Settings → System → Access, then run the check again.")
        } else {
            runCatching {
                val m = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
                val list = m.getActiveSessions(ComponentName(ctx, MediaListenerService::class.java))
                if (list.isEmpty()) line("No active media sessions.")
                list.forEach { c ->
                    val pkg = c.packageName
                    val md = c.metadata
                    val st = c.playbackState
                    val state = when (st?.state) {
                        PlaybackState.STATE_PLAYING -> "playing"; PlaybackState.STATE_PAUSED -> "paused"
                        PlaybackState.STATE_STOPPED -> "stopped"; PlaybackState.STATE_BUFFERING -> "buffering"
                        PlaybackState.STATE_NONE, null -> "none"; else -> "state ${st.state}"
                    }
                    line("• ${label(pkg)}  [$pkg]  $state" + if (suspect(pkg, label(pkg))) "  ← CarPlay app" else "")
                    if (md != null) {
                        line("    title:  ${md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "-"}")
                        line("    artist: ${md.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "-"}")
                        line("    album:  ${md.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "-"}")
                        val dur = md.getLong(MediaMetadata.METADATA_KEY_DURATION)
                        val art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
                        line("    length: ${if (dur > 0) "${dur / 1000}s" else "-"} · artwork: ${if (art != null) "${art.width}x${art.height}" else "none"}")
                        line("    keys: ${md.keySet().joinToString()}")
                    } else line("    no song info")
                    if (st != null) {
                        val a = st.actions
                        val acts = listOf(
                            PlaybackState.ACTION_PLAY to "play", PlaybackState.ACTION_PAUSE to "pause",
                            PlaybackState.ACTION_SKIP_TO_NEXT to "next", PlaybackState.ACTION_SKIP_TO_PREVIOUS to "prev",
                            PlaybackState.ACTION_SEEK_TO to "seek",
                        ).filter { a and it.first != 0L }.joinToString { it.second }
                        line("    controls: ${acts.ifBlank { "none" }} · position ${st.position / 1000}s")
                    }
                    suspects += pkg
                }
            }.onFailure { line("Could not read sessions: ${it.message}") }
        }
        line()

        // 3. Notifications.
        line("== Notifications ==")
        val svc = MediaListenerService.instance
        if (!access || svc == null) {
            line(if (!access) "Notification access is OFF." else "Notification listener not connected yet; try again in a few seconds.")
        } else {
            val all = runCatching { svc.activeNotifications.orEmpty().toList() }.getOrDefault(emptyList())
            val detailed = all.filter { it.packageName in suspects || suspect(it.packageName, label(it.packageName)) }
            if (detailed.isEmpty()) line("No notifications from CarPlay-like or media apps.")
            detailed.forEach { sbn ->
                val n = sbn.notification
                val ex = n.extras
                val chan = if (Build.VERSION.SDK_INT >= 26) n.channelId else null
                line("• ${label(sbn.packageName)}  [${sbn.packageName}] id ${sbn.id}" +
                    (if (sbn.isOngoing) " · ongoing" else "") + (n.category?.let { " · $it" } ?: "") + (chan?.let { " · channel $it" } ?: ""))
                fun x(key: String) = ex?.getCharSequence(key)?.toString()?.takeIf { it.isNotBlank() }
                x(Notification.EXTRA_TITLE)?.let { line("    title: $it") }
                x(Notification.EXTRA_TEXT)?.let { line("    text:  $it") }
                x(Notification.EXTRA_SUB_TEXT)?.let { line("    sub:   $it") }
                x(Notification.EXTRA_INFO_TEXT)?.let { line("    info:  $it") }
                x(Notification.EXTRA_BIG_TEXT)?.let { line("    big:   $it") }
                ex?.getString(Notification.EXTRA_TEMPLATE)?.let { line("    style: ${it.substringAfterLast('$')}") }
                @Suppress("DEPRECATION")
                val custom = n.contentView != null || n.bigContentView != null
                if (custom) line("    custom layout (text may be inside the layout, not readable)")
                line("    extras: ${ex?.keySet()?.joinToString().orEmpty()}")
            }
            val others = (all - detailed.toSet()).map { label(it.packageName) }.distinct()
            if (others.isNotEmpty()) line("Other apps with notifications: ${others.joinToString()}")
        }
        line()

        // 4. Song broadcasts.
        line("== Song broadcasts ==")
        line(BroadcastMeta.lastRaw ?: "None received since the app started.")
        line()

        // 5. What the app currently uses.
        line("== Baleno now ==")
        line("Now Playing source: ${NowPlaying.sourceName()}")
        line("Navigation source: ${NavWatcher.instruction.value?.let { "turn card active" } ?: "no turn-by-turn right now"}")
        return out.toString()
    }
}
