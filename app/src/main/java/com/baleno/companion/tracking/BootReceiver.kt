package com.baleno.companion.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.baleno.companion.BalenoApp

/** Starts trip logging when the head unit boots (ignition on) or after an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ok = intent.action in setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON", "com.htc.intent.action.QUICKBOOT_POWERON",
        )
        if (ok && BalenoApp.repo.prefs.current.autoStart) {
            TrackingService.start(context.applicationContext)
        }
    }
}
