package com.baleno.companion.tracking

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import com.baleno.companion.BalenoApp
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

        /** Boost steps for [kmh], starting from [steps] (keeps the hysteresis). 0 when [level] is off. */
        fun nextSteps(kmh: Double, level: String, steps: Int): Int {
            val (perStep, maxSteps) = profile(level) ?: return 0
            var s = steps.coerceIn(0, maxSteps)
            while (s < maxSteps && kmh >= (s + 1) * perStep) s++
            while (s > 0 && kmh < s * perStep - HYSTERESIS_KMH) s--
            return s
        }
    }

    /** Returns the volume to set, or null to leave it alone. */
    fun onSpeed(kmh: Double, level: String, current: Int, max: Int): Int? {
        val unit = unitFor(max)
        if (profile(level) == null) {      // switched off: give back your volume
            val back = if (boost > 0 && base >= 0 && current == lastSet) base else null
            reset()
            return back
        }
        if (base < 0 || (lastSet >= 0 && current != lastSet)) {
            base = (current - boost * unit).coerceAtLeast(0)   // you changed it (or first run)
        }
        var steps = nextSteps(kmh, level, boost)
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

/**
 * Digital boost: extra loudness applied to all music on the output (Android's loudness enhancer).
 * For head units that keep Android's volume at maximum and control loudness in their own amplifier,
 * where changing Android's volume can't make music louder.
 */
object DigitalBoost {
    private const val TAG = "DigitalBoost"
    private var effect: LoudnessEnhancer? = null
    /** null = not tried yet. */
    @Volatile var supported: Boolean? = null
        private set
    @Volatile var gainMb = 0
        private set

    @Synchronized
    fun set(mb: Int): Boolean {
        return try {
            if (mb <= 0) { off(); return true }
            val e = effect ?: LoudnessEnhancer(0).also { effect = it }
            e.setTargetGain(mb)
            e.enabled = true
            gainMb = mb
            supported = true
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Digital boost not available on this head unit", t)
            supported = false
            effect = null
            false
        }
    }

    @Synchronized
    fun off() {
        effect?.let { runCatching { it.setTargetGain(0); it.enabled = false; it.release() } }
        effect = null
        gainMb = 0
    }
}

/** Applies speed volume to the head unit, choosing Android volume or digital boost. */
object SpeedVolume {
    private const val TAG = "SpeedVolume"
    /** Extra loudness per step for the digital boost (300 mB = 3 dB), capped at 15 dB. */
    private const val BOOST_MB_PER_STEP = 300
    private const val BOOST_MAX_MB = 1_500

    private val model = SpeedVolumeModel()
    private var boostSteps = 0
    /** Set when Android silently ignored a volume change (so Auto switches to digital boost). */
    @Volatile private var systemIgnored = false
    private var lastMethod: String? = null

    /** While the in-car test runs, real GPS speeds are ignored. */
    @Volatile var simulating = false
        private set

    /** Live text for the test. */
    val testStatus = MutableStateFlow<String?>(null)

    private fun methodPref(): String = runCatching { BalenoApp.repo.prefs.current.speedVolumeMethod }.getOrDefault("auto")

    /** Which method to use right now, and why (shown in the test). */
    private fun decide(am: AudioManager): Pair<String, String> {
        val stream = AudioManager.STREAM_MUSIC
        val cur = am.getStreamVolume(stream)
        val max = am.getStreamMaxVolume(stream)
        return when (methodPref()) {
            "system" -> "system" to "Android volume (chosen in Settings)"
            "boost" -> "boost" to "digital boost (chosen in Settings)"
            else -> when {
                am.isVolumeFixed -> "boost" to "this head unit has a fixed Android volume"
                systemIgnored -> "boost" to "this head unit ignored Android volume changes"
                cur >= max && model.boost == 0 -> "boost" to "Android volume is already at maximum ($cur of $max)"
                else -> "system" to "Android volume ($cur of $max)"
            }
        }
    }

    @Synchronized
    fun onSpeed(context: Context, kmh: Double, level: String) {
        if (!simulating) apply(context, kmh, level)
    }

    @Synchronized
    private fun apply(context: Context, kmh: Double, level: String): String? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val stream = AudioManager.STREAM_MUSIC
        return try {
            val (method, why) = decide(am)
            if (method != lastMethod) {
                // Switching methods: undo the other one cleanly.
                if (method == "boost") { model.restore(am.getStreamVolume(stream))?.let { am.setStreamVolume(stream, it, 0) } }
                else { DigitalBoost.off(); boostSteps = 0 }
                lastMethod = method
            }
            if (method == "system") {
                val cur = am.getStreamVolume(stream)
                val max = am.getStreamMaxVolume(stream)
                val target = model.onSpeed(kmh, level, cur, max)
                if (target != null) {
                    am.setStreamVolume(stream, target, 0)
                    val readBack = am.getStreamVolume(stream)
                    if (readBack != target) {
                        systemIgnored = true      // Auto uses digital boost from now on
                        Log.i(TAG, "Android volume change ignored ($target requested, $readBack kept)")
                        return "${kmh.toInt()} km/h · head unit ignored the volume change ($target requested, still $readBack) → switching to digital boost"
                    }
                }
                val now = am.getStreamVolume(stream)
                "${kmh.toInt()} km/h · Android volume $now of $max (+${model.boost} steps) · $why"
            } else {
                boostSteps = SpeedVolumeModel.nextSteps(kmh, level, boostSteps)
                val mb = (boostSteps * BOOST_MB_PER_STEP).coerceAtMost(BOOST_MAX_MB)
                if (DigitalBoost.set(mb)) {
                    "${kmh.toInt()} km/h · digital boost +${mb / 100} dB (+$boostSteps steps) · $why"
                } else {
                    "${kmh.toInt()} km/h · this head unit blocks both Android volume and digital boost. Use its own speed-volume setting (see Settings)."
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Volume change failed", e)   // e.g. Do Not Disturb restrictions
            "Volume change was blocked by the head unit"
        }
    }

    /** Trip finished / logging stopped: return to your parked volume, boost off. */
    @Synchronized
    fun restore(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) runCatching {
            model.restore(am.getStreamVolume(AudioManager.STREAM_MUSIC))?.let { am.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) }
        }
        DigitalBoost.off()
        boostSteps = 0
    }

    /**
     * In-car test while parked: pretends to drive 0 → 100 → 0 km/h over ~25 s so you can hear the
     * volume rise and fall, then puts everything back. Play some music first.
     */
    fun runTest(context: Context, scope: CoroutineScope, level: String) {
        if (simulating) return
        val lvl = if (level == "off") "medium" else level
        simulating = true
        scope.launch {
            try {
                synchronized(this@SpeedVolume) { model.reset(); boostSteps = 0; lastMethod = null }
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                testStatus.value = "Checking… Android volume ${am.getStreamVolume(AudioManager.STREAM_MUSIC)} of " +
                    "${am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}, fixed: ${if (am.isVolumeFixed) "yes" else "no"}"
                delay(1_500)
                val speeds = (0..100 step 5) + (100 downTo 0 step 5)
                for (s in speeds) {
                    testStatus.value = apply(context, s.toDouble(), lvl)
                    delay(600)
                }
                restore(context)
                testStatus.value = "Test finished · volume restored"
                delay(5_000)
            } finally {
                testStatus.value = null
                synchronized(this@SpeedVolume) { model.reset(); boostSteps = 0; lastMethod = null }
                simulating = false
            }
        }
    }
}
