package com.baleno.companion.util

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Soft, premium car chimes, synthesised on the fly (no sound files): bell-like notes with a gentle
 * attack and a long natural decay, like a luxury car's warning chime, instead of telephone beeps.
 * They play on the navigation-guidance channel, so music dips briefly instead of being cut.
 */
object Chime {
    private const val TAG = "Chime"
    private const val RATE = 44_100

    /** A note: pitch (Hz), start (s), loudness 0..1. */
    internal data class Note(val hz: Double, val at: Double, val gain: Double = 1.0)

    enum class Kind(internal val notes: List<Note>, internal val decay: Double) {
        /** Above your speed limit (80 km/h by default): a calm two-note "ding-dong" descending a fourth. */
        Overspeed(listOf(Note(1318.5, 0.0), Note(987.8, 0.32, 0.9)), 0.55),
        /** Above 100 km/h: a brighter three-note rising chime, clearly different from the 80 one. */
        Hundred(listOf(Note(1046.5, 0.0, 0.85), Note(1318.5, 0.18, 0.9), Note(1568.0, 0.36)), 0.6),
        /** Speed camera: two quick, soft high taps. */
        Camera(listOf(Note(1760.0, 0.0, 0.8), Note(1760.0, 0.16, 0.8)), 0.25),
        /** Speed breaker ahead: one soft mid tap. */
        Breaker(listOf(Note(1174.7, 0.0, 0.8)), 0.3),
        /** Harsh braking / acceleration: a single low, discreet tick. */
        Harsh(listOf(Note(659.3, 0.0, 0.7)), 0.18),
        /** Break reminder: a slow, friendly three-note arpeggio. */
        Break(listOf(Note(784.0, 0.0, 0.8), Note(987.8, 0.25, 0.8), Note(1174.7, 0.5, 0.85)), 0.7),
    }

    private val cache = HashMap<Kind, ShortArray>()
    private val main = Handler(Looper.getMainLooper())

    @Synchronized
    private fun pcm(kind: Kind): ShortArray = cache.getOrPut(kind) {
        val end = kind.notes.maxOf { it.at } + kind.decay * 5
        val n = (end * RATE).toInt()
        val buf = DoubleArray(n)
        for (note in kind.notes) {
            val start = (note.at * RATE).toInt()
            for (i in start until n) {
                val t = (i - start).toDouble() / RATE
                val attack = min(1.0, t / 0.006)                  // 6 ms soft attack, no click
                val env = attack * exp(-t / kind.decay)
                // Fundamental plus soft overtones (a slightly inharmonic one gives the "bell" colour).
                val w = 2 * PI * note.hz * t
                val s = sin(w) + 0.35 * sin(2 * w) * exp(-t / (kind.decay * 0.5)) + 0.12 * sin(2.76 * w) * exp(-t / (kind.decay * 0.3))
                buf[i] += s * env * note.gain
            }
        }
        val peak = buf.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-6)
        val fadeOut = (0.05 * RATE).toInt()
        ShortArray(n) { i ->
            val fade = if (i > n - fadeOut) (n - i).toDouble() / fadeOut else 1.0
            (buf[i] / peak * 0.6 * fade * Short.MAX_VALUE).toInt().toShort()
        }
    }

    /** Plays [kind] once. Safe to call from any thread. */
    fun play(kind: Kind) {
        Thread {
            try {
                val data = pcm(kind)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder().setSampleRate(RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(data.size * 2)
                    .build()
                track.write(data, 0, data.size)
                track.play()
                main.postDelayed({ runCatching { track.stop(); track.release() } }, data.size * 1000L / RATE + 300)
            } catch (t: Throwable) {
                Log.w(TAG, "Chime failed", t)
            }
        }.start()
    }
}
