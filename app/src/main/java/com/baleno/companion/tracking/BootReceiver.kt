package com.baleno.companion.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.baleno.companion.BalenoApp

/** Starts trip logging when the head unit boots (ignition on) or after an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (BalenoApp.repo.prefs.current.autoStart) {
            TrackingService.start(context.applicationContext)
        }
    }
}
