package com.baleno.companion.util

import android.media.audiofx.Equalizer
import android.util.Log

/**
 * Audi B&O / BMW Harman-style sound profiles using Android's system equalizer on the global
 * output mix. Many head units allow it; some ROMs block global effects (then [supported] = false
 * and the head unit's own EQ app is the way to go).
 */
object SoundProfile {
    private const val TAG = "SoundProfile"
    val profiles = listOf(
        "flat" to "Flat",
        "bass" to "Bass",
        "vocal" to "Vocal",
        "concert" to "Concert hall",
        "night" to "Night",
    )

    private var eq: Equalizer? = null
    private var current: String? = null
    @Volatile var supported: Boolean? = null   // null = not tried yet
        private set

    /** Gain in dB for a band centred at [hz] for each profile. */
    private fun gainDb(profile: String, hz: Double): Double = when (profile) {
        "bass" -> when { hz < 150 -> 6.0; hz < 400 -> 3.0; hz < 4000 -> 0.0; else -> 1.5 }
        "vocal" -> when { hz < 150 -> -2.0; hz < 500 -> 0.0; hz < 1000 -> 1.5; hz < 5000 -> 4.0; else -> 1.0 }
        "concert" -> when { hz < 150 -> 3.5; hz < 500 -> 1.0; hz < 2000 -> -1.0; hz < 6000 -> 1.5; else -> 3.5 }
        "night" -> when { hz < 150 -> -5.0; hz < 400 -> -2.0; hz < 3000 -> 2.0; else -> -3.0 }
        else -> 0.0
    }

    @Synchronized
    fun apply(profile: String) {
        if (profile == current) return
        current = profile
        try {
            if (profile == "flat") {
                eq?.let { e -> runCatching { e.enabled = false; e.release() } }
                eq = null
                return
            }
            val e = eq ?: Equalizer(0, 0).also { eq = it }
            val (minMb, maxMb) = e.bandLevelRange.let { it[0].toInt() to it[1].toInt() }
            for (b in 0 until e.numberOfBands) {
                val hz = e.getCenterFreq(b.toShort()) / 1000.0
                val mb = (gainDb(profile, hz) * 100).toInt().coerceIn(minMb, maxMb)
                e.setBandLevel(b.toShort(), mb.toShort())
            }
            e.enabled = true
            supported = true
            Log.i(TAG, "Sound profile $profile applied (${e.numberOfBands} bands)")
        } catch (t: Throwable) {
            Log.w(TAG, "Equalizer not available on this head unit", t)
            supported = false
            eq = null
        }
    }
}
