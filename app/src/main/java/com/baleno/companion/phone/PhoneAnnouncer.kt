package com.baleno.companion.phone

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.baleno.companion.BalenoApp
import com.baleno.companion.tracking.Live
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Speaks phone notifications: automatically while driving (if enabled), or on demand from the
 * "Read aloud" button. Music is ducked while it speaks.
 */
object PhoneAnnouncer {
    private const val TAG = "PhoneAnnouncer"
    private var tts: TextToSpeech? = null
    private var ready = false
    private var appContext: Context? = null
    private var started = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var focus: AudioFocusRequest? = null

    fun start(context: Context) {
        if (started) return
        started = true
        appContext = context.applicationContext
        scope.launch {
            PhoneLink.incoming.collect { n ->
                val s = BalenoApp.repo.prefs.current
                val driving = Live.status.value.gpsFix && Live.status.value.speedKmh > 10
                if (driving && s.phoneReadAloud && !(s.phoneCallsOnly && !isCall(n))) speak(n, hideText = s.phoneHideText)
            }
        }
    }

    fun isCall(n: PhoneNotif) = n.app.equals("Phone", true) || n.pkg.contains("dialer") || n.pkg.contains("telecom") ||
        n.pkg == "com.apple.mobilephone" || n.title.contains("call", true)

    /** Reads one notification aloud ("WhatsApp from Mom: Reached office?"). */
    fun speak(n: PhoneNotif, hideText: Boolean = false) {
        val text = buildString {
            append(n.app).append(" from ").append(n.title.ifBlank { "your phone" })
            if (!hideText && n.text.isNotBlank()) append(": ").append(n.text.take(220))
        }
        say(text)
    }

    private fun say(text: String) {
        val ctx = appContext ?: return
        val engine = tts
        if (engine != null && ready) {
            duck(ctx)
            engine.speak(text, TextToSpeech.QUEUE_ADD, null, "n" + System.nanoTime())
            return
        }
        tts = TextToSpeech(ctx) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (!ready) { Log.w(TAG, "No text-to-speech engine"); return@TextToSpeech }
            tts?.apply {
                language = if (isLanguageAvailable(Locale("en", "IN")) >= TextToSpeech.LANG_AVAILABLE) Locale("en", "IN") else Locale.ENGLISH
                setSpeechRate(0.95f)
                setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { abandon(ctx) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { abandon(ctx) }
                })
                duck(ctx)
                speak(text, TextToSpeech.QUEUE_ADD, null, "n" + System.nanoTime())
            }
        }
    }

    private fun duck(ctx: Context) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                ).build()
            focus = req
            am.requestAudioFocus(req)
        }
    }

    private fun abandon(ctx: Context) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) focus?.let { am.abandonAudioFocusRequest(it) }
    }
}
