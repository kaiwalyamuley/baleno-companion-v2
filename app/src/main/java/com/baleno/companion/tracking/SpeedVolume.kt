package com.baleno.companion.tracking

import android.content.Context
import android.media.AudioManager
import android.util.Log

/**
 * Speed-adaptive media volume: raises music a step at a time as road and wind noise grow with
 * speed, and lowers it again as you slow down.
 *
 * Your own volume choice always wins: if you change the volume, that becomes the new "parked"
 * level and the speed boost is added on top of it. Hysteresis stops it hunting up and down
 * around a threshold.
 */
object SpeedVolume {
    private const val TAG = "SpeedVolume"
    private const val HYSTERESIS_KMH = 8.0

    private var base = -1        // volume you'd have when stopped
    private var boost = 0        // boost steps currently applied
    private var lastSet = -1     // volume we last set (to detect your own changes)

    /** km/h per boost step and the maximum number of steps for each level. */
    private fun profile(level: String): Pair<Double, Int>? = when (level) {
        "low" -> 45.0 to 2
        "medium" -> 32.0 to 3
        "high" -> 24.0 to 5
        else -> null
    }

    @Synchronized
    fun onSpeed(context: Context, kmh: Double, level: String) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val stream = AudioManager.STREAM_MUSIC
        try {
            val cur = am.getStreamVolume(stream)
            val max = am.getStreamMaxVolume(stream)
            val prof = profile(level)
            // One "step" ≈ 1/15 of the range, so it feels the same on units with 15 or 40 levels.
            val unit = maxOf(1, max / 15)

            if (prof == null) {          // switched off: give back your volume
                if (boost > 0 && base >= 0 && cur == lastSet) am.setStreamVolume(stream, base, 0)
                reset()
                return
            }
            if (base < 0 || (lastSet >= 0 && cur != lastSet)) {
                base = (cur - boost * unit).coerceAtLeast(0)   // you changed it (or first run)
            }
            val (perStep, maxSteps) = prof
            var steps = boost
            while (steps < maxSteps && kmh >= (steps + 1) * perStep) steps++
            while (steps > 0 && kmh < steps * perStep - HYSTERESIS_KMH) steps--
            // Never boost from silence: muted / zero volume stays that way.
            if (base == 0) steps = 0

            val target = (base + steps * unit).coerceIn(0, max)
            boost = steps
            if (target != cur) {
                am.setStreamVolume(stream, target, 0)
                Log.i(TAG, "Speed ${kmh.toInt()} km/h → volume $target (base $base, +$steps)")
            }
            lastSet = target
        } catch (e: Exception) {
            Log.w(TAG, "Volume change failed", e)   // e.g. Do Not Disturb restrictions
        }
    }

    /** Trip finished / logging stopped: return to your parked volume. */
    @Synchronized
    fun restore(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            if (boost > 0 && base >= 0 && am.getStreamVolume(AudioManager.STREAM_MUSIC) == lastSet) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, base, 0)
            }
        }
        reset()
    }

    private fun reset() {
        base = -1; boost = 0; lastSet = -1
    }
}
