package com.baleno.phonelink

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * Reads the phone's notifications and forwards them to the car over [Link].
 * Skips ongoing/system notifications (music players, downloads, this app) and group summaries.
 * Reply actions are remembered so the car can send a quick reply.
 */
class NotifListener : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
        syncAll()
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!Link.prefs(this).getBoolean("enabled", true)) return
        toJson(sbn, sync = false)?.let { Link.send(it) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (worthSending(sbn)) Link.send(JSONObject().put("t", "remove").put("id", sbn.key))
        replies.remove(sbn.key)
        actions.remove(sbn.key)
    }

    private fun worthSending(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        if (sbn.packageName == packageName) return false
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return false
        val call = n.category == Notification.CATEGORY_CALL || n.category == Notification.CATEGORY_MISSED_CALL
        if (sbn.isOngoing && !call) return false
        if (n.category == Notification.CATEGORY_TRANSPORT || n.category == Notification.CATEGORY_PROGRESS ||
            n.category == Notification.CATEGORY_SERVICE || n.category == Notification.CATEGORY_SYSTEM) return false
        return true
    }

    private fun toJson(sbn: StatusBarNotification, sync: Boolean): JSONObject? {
        if (!worthSending(sbn)) return null
        val n = sbn.notification
        val ex: Bundle = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = lastMessage(ex) ?: (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return null
        val replyAction = n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
        if (replyAction != null) replies[sbn.key] = replyAction
        // Plain buttons (Answer, Decline, Call back, Mark as read…) the car can press.
        val buttons = n.actions?.filter { it.remoteInputs.isNullOrEmpty() && it.actionIntent != null }?.take(3).orEmpty()
        if (buttons.isNotEmpty()) actions[sbn.key] = buttons else actions.remove(sbn.key)
        val cat = when (n.category) {
            Notification.CATEGORY_CALL -> "call"
            Notification.CATEGORY_MISSED_CALL -> "missed_call"
            null -> ""
            else -> n.category
        }
        return JSONObject()
            .put("cat", cat)
            .put("ongoing", sbn.isOngoing)
            .put("actions", org.json.JSONArray(buttons.map { it.title?.toString().orEmpty() }))
            .put("t", "post")
            .put("id", sbn.key)
            .put("pkg", sbn.packageName)
            .put("app", appName(sbn.packageName))
            .put("title", title.take(80))
            .put("text", text.take(400))
            .put("time", sbn.postTime)
            .put("reply", replyAction != null)
            .put("sync", sync)
            .put("icon", icon(sbn.packageName))
    }

    /** Messaging-style notifications (WhatsApp etc.) carry the latest message here. */
    private fun lastMessage(ex: Bundle): String? {
        @Suppress("DEPRECATION")
        val msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return null
        val last = msgs.lastOrNull() as? Bundle ?: return null
        return last.getCharSequence("text")?.toString()
    }

    private fun appName(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg.substringAfterLast('.'))

    /** Small PNG of the app icon (cached), so the car shows the real WhatsApp/Gmail icon. */
    private fun icon(pkg: String): String = iconCache.getOrPut(pkg) {
        runCatching {
            val d = packageManager.getApplicationIcon(pkg)
            val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 48, 48)
            d.draw(Canvas(bmp))
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrDefault("")
    }

    companion object {
        @Volatile var instance: NotifListener? = null
        private val replies = HashMap<String, Notification.Action>()
        private val actions = HashMap<String, List<Notification.Action>>()

        /** Presses a notification button (e.g. Answer / Decline on a call) for the car. */
        fun action(key: String, index: Int) {
            val l = instance ?: return
            val a = actions[key]?.getOrNull(index) ?: return
            runCatching { a.actionIntent.send(l, 0, Intent()) }.onFailure { Log.w("NotifListener", "action failed", it) }
        }
        private val iconCache = HashMap<String, String>()

        /** Sends every current notification (after the car connects). */
        fun syncAll() {
            val l = instance ?: return
            if (!Link.connected.value) return
            runCatching {
                Link.send(JSONObject().put("t", "clear"))
                l.activeNotifications?.sortedBy { it.postTime }?.takeLast(20)?.forEach { sbn ->
                    l.toJson(sbn, sync = true)?.let { Link.send(it) }
                }
            }.onFailure { Log.w("NotifListener", "sync failed", it) }
        }

        fun reply(key: String, text: String) {
            val l = instance ?: return
            val action = replies[key] ?: return
            runCatching {
                val intent = Intent()
                val bundle = Bundle()
                action.remoteInputs.filter { it.allowFreeFormInput }.forEach { bundle.putCharSequence(it.resultKey, text) }
                RemoteInput.addResultsToIntent(action.remoteInputs, intent, bundle)
                action.actionIntent.send(l, 0, intent)
            }.onFailure { Log.w("NotifListener", "reply failed", it) }
        }

        fun dismiss(key: String) {
            runCatching { instance?.cancelNotification(key) }
        }
    }
}
