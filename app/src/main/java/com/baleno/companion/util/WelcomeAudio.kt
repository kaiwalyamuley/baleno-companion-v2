package com.baleno.companion.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.baleno.companion.BalenoApp
import com.baleno.companion.data.DueLevel
import com.baleno.companion.data.Repository
import com.baleno.companion.data.due
import com.baleno.companion.ui.greeting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Ignition welcome: a soft, warm chime (synthesized in code: pad + bell arpeggio + room reverb)
 * with a calm spoken greeting that begins as the chime fades. Music is ducked while it plays.
 */
object WelcomeAudio {
    private const val TAG = "WelcomeAudio"
    private const val SR = 44_100
    private const val VOICE_START_MS = 1_900L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var busy = false

    private val mediaAttrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /** Rendered once and reused. */
    private val chimePcm: ShortArray by lazy { renderChime() }

    /** [test] plays both parts even if they are switched off in Settings. */
    fun play(context: Context, test: Boolean = false) {
        val ctx = context.applicationContext
        val s = BalenoApp.repo.prefs.current
        val chime = test || s.welcomeSound
        val voice = test || s.welcomeVoice
        if (!chime && !voice) return
        if (busy) return
        busy = true
        scope.launch {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val focus = requestFocus(am)
            try {
                val chimeJob = if (chime) async { playChime() } else null
                if (voice) {
                    if (chime) delay(VOICE_START_MS)      // voice enters as the chime blooms out
                    speak(ctx, buildGreeting())
                }
                chimeJob?.await()
            } catch (e: Exception) {
                Log.w(TAG, "Welcome audio failed", e)
            } finally {
                abandonFocus(am, focus)
                busy = false
            }
        }
    }

    private suspend fun buildGreeting(): String {
        val repo = BalenoApp.repo
        val s = repo.prefs.current
        val sb = StringBuilder(greeting(System.currentTimeMillis(), s.driverName))
        sb.append(". Welcome back to your Baleno.")
        runCatching {
            val odo = Repository.odometerKm(s)
            val now = System.currentTimeMillis()
            val items = withTimeoutOrNull(2_000) { repo.maintenance.first() }.orEmpty()
            // Up to two reminders, most urgent first; dates (insurance, PUC) are spoken precisely.
            val spoken = items.map { it to it.due(odo, now) }
                .filter { it.second.level == DueLevel.OVERDUE || it.second.level == DueLevel.SOON }
                .sortedBy { it.second.level.rank }
                .take(2)
                .map { (item, d) ->
                    val days = d.daysLeft
                    when {
                        days != null && days < 0 -> "${item.name} expired ${-days} ${if (days == -1L) "day" else "days"} ago"
                        days != null && days == 0L -> "${item.name} is due today"
                        days != null && days < 15 -> "${item.name} is due in $days ${if (days == 1L) "day" else "days"}"
                        d.level == DueLevel.OVERDUE -> "${item.name} is overdue"
                        else -> "${item.name} is due soon"
                    }
                }
            if (spoken.isNotEmpty()) sb.append(" A gentle reminder: ${spoken.joinToString(", and ")}.")
        }
        sb.append(" Have a lovely drive.")
        return sb.toString()
    }

    // ───────────── Chime synthesis ─────────────

    private fun renderChime(): ShortArray {
        val total = (SR * 4.4).toInt()
        val dry = FloatArray(total)

        // Warm pad: E♭3 – G3 – B♭3, slow swell in and out.
        for (f in doubleArrayOf(155.56, 196.00, 233.08)) {
            for (i in 0 until total) {
                val t = i.toDouble() / SR
                val env = smooth(t / 0.9) * smooth((3.6 - t) / 1.6)
                val v = sin(2 * PI * f * t) + 0.5 * sin(2 * PI * f * 1.004 * t)   // gentle chorus
                dry[i] += (0.10 * env * v).toFloat()
            }
        }

        // Bell arpeggio: G4, B♭4, D5, F5, then a soft E♭5 to resolve.
        val bells = listOf(392.00 to 0.30, 466.16 to 0.52, 587.33 to 0.74, 698.46 to 0.96, 622.25 to 1.32)
        bells.forEachIndexed { idx, (f, start) ->
            val s0 = (start * SR).toInt()
            val tau = if (idx == bells.lastIndex) 1.4 else 0.9
            val amp = if (idx == bells.lastIndex) 0.30 else 0.24
            for (i in s0 until total) {
                val t = (i - s0).toDouble() / SR
                val env = smooth(t / 0.018) * exp(-t / tau)
                if (env < 1e-4 && t > 0.1) break
                val v = sin(2 * PI * f * t) +
                    0.45 * sin(2 * PI * f * 1.003 * t) +       // shimmer
                    0.16 * sin(2 * PI * f * 2.0 * t) * exp(-t / 0.35) +
                    0.05 * sin(2 * PI * f * 3.01 * t) * exp(-t / 0.2)
                dry[i] += (amp * env * v).toFloat()
            }
        }

        // Room: Schroeder reverb (4 combs → 2 all-passes), mixed in softly.
        val wet = reverb(dry)
        val mixed = FloatArray(total) { dry[it] * 0.78f + wet[it] * 0.42f }

        // Warmth: gentle low-pass, then normalise quietly and fade the tail.
        var y = 0f
        val a = 0.32f
        for (i in mixed.indices) {
            y += a * (mixed[i] - y)
            mixed[i] = y
        }
        var peak = 1e-6f
        for (x in mixed) if (abs(x) > peak) peak = abs(x)
        val fade = (SR * 0.5).toInt()
        return ShortArray(total) { i ->
            val f = if (i > total - fade) (total - i).toFloat() / fade else 1f
            (mixed[i] / peak * 0.40f * f * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun smooth(x: Double): Double {
        val c = x.coerceIn(0.0, 1.0)
        return c * c * (3 - 2 * c)
    }

    private fun reverb(input: FloatArray): FloatArray {
        val out = FloatArray(input.size)
        for ((ms, fb) in listOf(29.7 to 0.80f, 37.1 to 0.78f, 41.1 to 0.76f, 43.7 to 0.74f)) {
            val d = (ms * SR / 1000).toInt()
            val buf = FloatArray(d)
            var idx = 0
            for (i in input.indices) {
                val delayed = buf[idx]
                buf[idx] = input[i] + delayed * fb
                out[i] += delayed * 0.25f
                idx = (idx + 1) % d
            }
        }
        var sig = out
        for ((ms, g) in listOf(5.0 to 0.7f, 1.7 to 0.7f)) {
            val d = (ms * SR / 1000).toInt().coerceAtLeast(1)
            val buf = FloatArray(d)
            var idx = 0
            val res = FloatArray(sig.size)
            for (i in sig.indices) {
                val delayed = buf[idx]
                val v = sig[i] + -g * delayed
                res[i] = delayed + g * v
                buf[idx] = v
                idx = (idx + 1) % d
            }
            sig = res
        }
        return sig
    }

    private suspend fun playChime() = withContext(Dispatchers.Default) {
        val pcm = chimePcm
        val track = AudioTrack.Builder()
            .setAudioAttributes(mediaAttrs)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SR)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(pcm.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            delay(pcm.size * 1000L / SR + 150)
            track.stop()
        } finally {
            track.release()
        }
    }

    // ───────────── Voice ─────────────

    private fun pickVoice(t: TextToSpeech): Voice? = runCatching {
        val voices = t.voices.orEmpty().filter { !it.isNetworkConnectionRequired && it.features?.contains("notInstalled") != true }
        val inEnglish = voices.filter { it.locale.language == "en" }
        (inEnglish.filter { it.locale.country == "IN" }.ifEmpty { inEnglish.filter { it.locale.country == "GB" } }.ifEmpty { inEnglish })
            .maxByOrNull { it.quality }
    }.getOrNull()

    private suspend fun speak(context: Context, text: String) {
        withTimeoutOrNull(25_000) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    var tts: TextToSpeech? = null
                    fun finish() {
                        tts?.shutdown()
                        if (cont.isActive) cont.resume(Unit)
                    }
                    tts = TextToSpeech(context) { status ->
                        val t = tts
                        if (status != TextToSpeech.SUCCESS || t == null) {
                            Log.w(TAG, "Text-to-speech unavailable (status $status)")
                            finish()
                            return@TextToSpeech
                        }
                        val voice = pickVoice(t)
                        if (voice != null) t.voice = voice
                        else t.language = Locale("en", "IN").takeIf { t.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE } ?: Locale.UK
                        t.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        t.setSpeechRate(0.88f)   // calm, unhurried
                        t.setPitch(1.0f)
                        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {}
                            override fun onDone(utteranceId: String?) = finish()

                            @Deprecated("Deprecated in Android API 21")
                            override fun onError(utteranceId: String?) = finish()
                        })
                        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0.8f) }
                        if (t.speak(text, TextToSpeech.QUEUE_FLUSH, params, "welcome") != TextToSpeech.SUCCESS) finish()
                    }
                    cont.invokeOnCancellation { tts?.shutdown() }
                }
            }
        }
    }

    // ───────────── Audio focus ─────────────

    @Suppress("DEPRECATION")
    private fun requestFocus(am: AudioManager): Any? = runCatching {
        if (Build.VERSION.SDK_INT >= 26) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(mediaAttrs)
                .build()
            am.requestAudioFocus(req)
            req
        } else {
            am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            null
        }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun abandonFocus(am: AudioManager, token: Any?) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 26 && token is AudioFocusRequest) am.abandonAudioFocusRequest(token)
            else am.abandonAudioFocus(null)
        }
    }

    @Suppress("unused")
    private fun clamp01(x: Float) = min(1f, x.coerceAtLeast(0f))
}
