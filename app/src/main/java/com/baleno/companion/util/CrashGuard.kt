package com.baleno.companion.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import com.baleno.companion.BalenoApp
import com.baleno.companion.tracking.TrackingService
import com.baleno.companion.ui.MainActivity
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * v2 robustness:
 *  - Any crash is written to crashes.txt (shown in Settings → Health) and the app restarts
 *    itself 2 s later, unless it crashed 3 times within a minute (then it stays closed).
 *  - A watchdog alarm checks every 15 minutes that trip logging is running and restarts it.
 */
object CrashGuard {
    private const val TAG = "CrashGuard"
    private const val PREFS = "crashguard"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                record(app, thread.name, error)
                if (!crashLoop(app)) scheduleRestart(app)
            } catch (ignored: Throwable) {
                Log.w(TAG, "Crash handler failed", ignored)
            }
            if (previous != null && crashLoop(app)) previous.uncaughtException(thread, error)
            android.os.Process.killProcess(android.os.Process.myPid())
            exitProcess(10)
        }
        scheduleWatchdog(app)
    }

    private fun record(context: Context, thread: String, error: Throwable) {
        val sw = StringWriter()
        error.printStackTrace(PrintWriter(sw))
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val entry = "── $stamp · thread $thread ──\n${sw.toString().take(4_000)}\n"
        val f = File(context.filesDir, "crashes.txt")
        val old = if (f.exists()) f.readText().takeLast(16_000) else ""
        f.writeText(entry + old)
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val times = (sp.getString("times", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }
        val now = System.currentTimeMillis()
        sp.edit()
            .putString("times", (times.filter { now - it < 60_000 } + now).joinToString(","))
            .putInt("total", sp.getInt("total", 0) + 1)
            .putLong("last", now)
            .commit()
        Log.e(TAG, "Crash recorded", error)
    }

    private fun crashLoop(context: Context): Boolean {
        val times = (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("times", "") ?: "")
            .split(',').mapNotNull { it.toLongOrNull() }
        return times.count { System.currentTimeMillis() - it < 60_000 } >= 3
    }

    private fun scheduleRestart(context: Context) {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val pi = PendingIntent.getActivity(context, 7, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 2_000, pi)
    }

    private fun scheduleWatchdog(context: Context) {
        val pi = PendingIntent.getBroadcast(
            context, 8, Intent(context, WatchdogReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            AlarmManager.INTERVAL_FIFTEEN_MINUTES, pi,
        )
    }

    /** For Settings → Health. */
    fun summary(context: Context): String {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val total = sp.getInt("total", 0)
        if (total == 0) return "No crashes recorded"
        val last = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(sp.getLong("last", 0)))
        return "$total recorded · last $last (restarted automatically)"
    }

    fun log(context: Context): String =
        File(context.filesDir, "crashes.txt").takeIf { it.exists() }?.readText()?.take(6_000) ?: "No crashes recorded."

    fun clear(context: Context) {
        File(context.filesDir, "crashes.txt").delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}

/** Every ~15 min: make sure trip logging is running (if auto-start is on). */
class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching {
            if (BalenoApp.repo.prefs.current.autoStart && !com.baleno.companion.tracking.Live.status.value.tracking) {
                TrackingService.start(context)
            }
        }
    }
}
