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
                when {
                    n.isIncomingCall -> if (s.phoneReadAloud) say("Call from ${n.title.ifBlank { "unknown number" }}")
                    driving && s.phoneReadAloud && !(s.phoneCallsOnly && !isCall(n)) -> speak(n, hideText = s.phoneHideText)
                }
            }
        }
        // Audi-style summary a little after a drive starts: "You have 3 unread messages, from …".
        scope.launch {
            var lastTrip: Long? = null
            Live.status.collect { st ->
                val trip = st.tripId
                if (trip != null && trip != lastTrip) {
                    lastTrip = trip
                    kotlinx.coroutines.delay(20_000)
                    if (BalenoApp.repo.prefs.current.driveSummary) summarize()
                }
            }
        }
    }

    /** Messages worth summarising (not calls or ongoing items). */
    fun unreadMessages(): List<PhoneNotif> = PhoneLink.notifications.value.filter { !it.ongoing && it.category != "call" }

    /** Shown on screen with a "Read all" button while the summary is spoken. */
    val summary = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    fun summarize() {
        val msgs = unreadMessages()
        if (msgs.isEmpty()) return
        val senders = msgs.map { it.title.ifBlank { it.app } }.distinct()
        val who = when (senders.size) {
            1 -> senders[0]
            2 -> "${senders[0]} and ${senders[1]}"
            else -> senders.take(3).dropLast(1).joinToString(", ") + " and " + senders.take(3).last() + if (senders.size > 3) " and others" else ""
        }
        val text = "You have ${msgs.size} unread ${if (msgs.size == 1) "message" else "messages"}, from $who."
        summary.value = text
        say("$text Say read my messages, or tap Read all.")
        scope.launch { kotlinx.coroutines.delay(15_000); if (summary.value == text) summary.value = null }
    }

    /** Reads up to five unread messages, newest first. */
    fun readAll() {
        summary.value = null
        val msgs = unreadMessages().take(5)
        if (msgs.isEmpty()) { say("No unread messages."); return }
        val hide = BalenoApp.repo.prefs.current.phoneHideText && Live.status.value.speedKmh > 10
        msgs.forEach { speak(it, hideText = hide) }
    }

    fun isCall(n: PhoneNotif) = n.category == "call" || n.category == "missed_call" || n.app.equals("Phone", true) ||
        n.pkg.contains("dialer") || n.pkg.contains("telecom") || n.pkg == "com.apple.mobilephone"

    /** Reads one notification aloud ("WhatsApp from Mom: Reached office?"). */
    fun speak(n: PhoneNotif, hideText: Boolean = false) {
        val text = buildString {
            append(n.app).append(" from ").append(n.title.ifBlank { "your phone" })
            if (!hideText && n.text.isNotBlank()) append(": ").append(n.text.take(220))
        }
        say(text)
    }

    /** Speaks any sentence (used by the voice assistant too). */
    fun say(text: String) {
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
