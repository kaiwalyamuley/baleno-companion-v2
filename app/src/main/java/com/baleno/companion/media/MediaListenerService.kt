package com.baleno.companion.media

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Exists so the user can grant "Notification access". That access lets the app follow media
 * sessions (Now Playing) and read navigation apps' turn-by-turn notifications. Nothing else is
 * read or stored.
 */
class MediaListenerService : NotificationListenerService() {

    companion object {
        /** The connected listener, for the CarPlay check. */
        @Volatile var instance: MediaListenerService? = null
    }

    override fun onListenerConnected() {
        instance = this
        NowPlaying.start(applicationContext)
        runCatching {
            activeNotifications?.forEach {
                NavWatcher.onPosted(this, it)
                MediaNotif.onPosted(this, it)
            }
        }.onFailure { Log.w("MediaListener", "Could not read active notifications", it) }
    }

    override fun onListenerDisconnected() {
        instance = null
        NavWatcher.clear()
        MediaNotif.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        NavWatcher.onPosted(this, sbn)
        MediaNotif.onPosted(this, sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        NavWatcher.onRemoved(sbn)
        MediaNotif.onRemoved(sbn)
    }
}
