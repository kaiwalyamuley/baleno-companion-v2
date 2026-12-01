package com.baleno.companion.tracking

import android.content.Context
import android.media.AudioManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * The speed-volume decisions, with no Android in it (so it can be unit-tested).
 *
 * Raises music a step at a time as road and wind noise grow with speed, and lowers it again as you
 * slow down. Your own volume choice always wins: if the volume differs from what we last set, that
 * becomes the new "parked" level and the boost is added on top. Hysteresis stops it hunting up and
 * down around a threshold. Zero / muted volume is never boosted.
 */
class SpeedVolumeModel {
    var base = -1        // volume you'd have when stopped
        private set
    var boost = 0        // boost steps currently applied
        private set
    private var lastSet = -1

    companion object {
        const val HYSTERESIS_KMH = 8.0

        /** km/h per boost step and the maximum number of steps for each level. */
        fun profile(level: String): Pair<Double, Int>? = when (level) {
            "low" -> 45.0 to 2
            "medium" -> 32.0 to 3
            "high" -> 24.0 to 5
            else -> null
        }

        /** One "step" ≈ 1/15 of the range, so it feels the same on units with 15 or 40 levels. */
        fun unitFor(max: Int) = maxOf(1, max / 15)
    }

    /** Returns the volume to set, or null to leave it alone. */
    fun onSpeed(kmh: Double, level: String, current: Int, max: Int): Int? {
        val prof = profile(level)
        val unit = unitFor(max)
        if (prof == null) {      // switched off: give back your volume
            val back = if (boost > 0 && base >= 0 && current == lastSet) base else null
            reset()
            return back
        }
        if (base < 0 || (lastSet >= 0 && current != lastSet)) {
            base = (current - boost * unit).coerceAtLeast(0)   // you changed it (or first run)
        }
        val (perStep, maxSteps) = prof
        var steps = boost
        while (steps < maxSteps && kmh >= (steps + 1) * perStep) steps++
        while (steps > 0 && kmh < steps * perStep - HYSTERESIS_KMH) steps--
        if (base == 0) steps = 0
        val target = (base + steps * unit).coerceIn(0, max)
        boost = steps
        lastSet = target
        return if (target != current) target else null
    }

    /** Trip finished: the volume to return to, or null. */
    fun restore(current: Int): Int? {
        val back = if (boost > 0 && base >= 0 && current == lastSet) base else null
        reset()
        return back
    }

    fun reset() { base = -1; boost = 0; lastSet = -1 }
}

/** Applies [SpeedVolumeModel] to the head unit's music volume. */
object SpeedVolume {
    private const val TAG = "SpeedVolume"
    private val model = SpeedVolumeModel()

    /** While the in-car test runs, real GPS speeds are ignored. */
    @Volatile var simulating = false
        private set

    /** Live text for the test ("64 km/h → volume 11 (base 8, +2)"). */
    val testStatus = MutableStateFlow<String?>(null)

    @Synchronized
    fun onSpeed(context: Context, kmh: Double, level: String) {
        if (!simulating) apply(context, kmh, level)
    }

    @Synchronized
    private fun apply(context: Context, kmh: Double, level: String): String? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val stream = AudioManager.STREAM_MUSIC
        return try {
            val cur = am.getStreamVolume(stream)
            val max = am.getStreamMaxVolume(stream)
            val target = model.onSpeed(kmh, level, cur, max)
            if (target != null) {
                am.setStreamVolume(stream, target, 0)
                Log.i(TAG, "Speed ${kmh.toInt()} km/h → volume $target (base ${model.base}, +${model.boost})")
            }
            val now = am.getStreamVolume(stream)
            "${kmh.toInt()} km/h → volume $now of $max (base ${model.base}, +${model.boost} steps)"
        } catch (e: Exception) {
            Log.w(TAG, "Volume change failed", e)   // e.g. Do Not Disturb restrictions
            "Volume change was blocked by the head unit"
        }
    }

    /** Trip finished / logging stopped: return to your parked volume. */
    @Synchronized
    fun restore(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching { model.restore(am.getStreamVolume(AudioManager.STREAM_MUSIC))?.let { am.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) } }
    }

    /**
     * In-car test while parked: pretends to drive 0 → 100 → 0 km/h over ~25 s so you can hear the
     * volume rise and fall, then puts your volume back. Play some music first.
     */
    fun runTest(context: Context, scope: CoroutineScope, level: String) {
        if (simulating) return
        val lvl = if (level == "off") "medium" else level
        simulating = true
        scope.launch {
            try {
                synchronized(this@SpeedVolume) { model.reset() }
                val speeds = (0..100 step 5) + (100 downTo 0 step 5)
                for (s in speeds) {
                    testStatus.value = apply(context, s.toDouble(), lvl)
                    delay(600)
                }
                restore(context)
                testStatus.value = "Test finished · volume restored"
                delay(4_000)
            } finally {
                testStatus.value = null
                synchronized(this@SpeedVolume) { model.reset() }
                simulating = false
            }
        }
    }
}
