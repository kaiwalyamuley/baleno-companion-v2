package com.baleno.companion.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.baleno.companion.BalenoApp
import com.baleno.companion.phone.PhoneAnnouncer
import com.baleno.companion.phone.PhoneLink
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Accent2
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.util.Fmt
import com.baleno.companion.util.Weather
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

/** Opens the assistant from anywhere (long-press Home in the dock, or the mic button). */
object Voice {
    val open = MutableStateFlow(false)
    fun start() { open.value = true }
}

private val Hints = listOf("Navigate home", "Play Arijit Singh", "Read my messages", "Call Mom", "Find petrol")

/**
 * Mercedes-style voice assistant. Uses the head unit's speech recognition (Google app / Android
 * speech services); falls back to the system voice dialog; explains if neither is installed.
 */
@Composable
fun VoiceOverlay(onOpenTab: (Tab) -> Unit) {
    val open by Voice.open.collectAsState()
    if (!open) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var heard by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf<String?>(null) }
    var listening by remember { mutableStateOf(false) }
    var level by remember { mutableFloatStateOf(0f) }
    var permission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        permission = ok
        if (!ok) { reply = "Microphone permission is needed for voice commands."; scope.launch { delay(2500); Voice.open.value = false } }
    }
    fun finish(text: String) {
        heard = text
        listening = false
        scope.launch {
            val r = VoiceCommands.handle(context, text, scope, onOpenTab)
            reply = r
            PhoneAnnouncer.start(context)
            PhoneAnnouncer.say(r)
            delay(2_600)
            Voice.open.value = false
        }
    }
    // Fallback: the system's own voice dialog.
    val systemDialog = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (text.isNullOrBlank()) Voice.open.value = false else finish(text)
    }

    LaunchedEffect(Unit) { if (!permission) askMic.launch(Manifest.permission.RECORD_AUDIO) }

    DisposableEffect(permission) {
        var recognizer: SpeechRecognizer? = null
        if (permission) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) { listening = true }
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) { level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() { listening = false }
                        override fun onError(error: Int) {
                            listening = false
                            if (reply == null) {
                                reply = if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                                    "I didn't catch that. Hold Home and try again." else "Voice isn't available right now (no internet?)."
                                scope.launch { delay(2_200); Voice.open.value = false }
                            }
                        }
                        override fun onResults(results: Bundle?) {
                            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                            if (text.isNullOrBlank()) onError(SpeechRecognizer.ERROR_NO_MATCH) else finish(text)
                        }
                        override fun onPartialResults(partial: Bundle?) {
                            partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { if (it.isNotBlank()) heard = it }
                        }
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                    startListening(intent)
                }
            } else {
                try {
                    systemDialog.launch(intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a command"))
                } catch (e: ActivityNotFoundException) {
                    reply = "Speech recognition isn't installed. Install the Google app on the head unit to use voice."
                    scope.launch { delay(3_500); Voice.open.value = false }
                }
            }
        }
        onDispose { runCatching { recognizer?.destroy() } }
    }

    // ── Overlay ──
    val pulse = rememberInfiniteTransition(label = "voice")
    val breathe by pulse.animateFloat(0.92f, 1.08f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "breathe")
    val voice by animateFloatAsState(level, tween(120), label = "level")
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).pressable { Voice.open.value = false },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(170.dp).scale(breathe + voice * 0.35f).clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Accent.copy(alpha = 0.55f), Accent2.copy(alpha = 0.18f), Color.Transparent)))
                )
                Box(Modifier.size(92.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Mic, contentDescription = "Listening", tint = Color(0xFF160805), modifier = Modifier.size(42.dp))
                }
            }
            Text(
                reply ?: heard.ifBlank { if (listening) "Listening…" else "Say a command" },
                fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Color.White, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 700.dp),
            )
            if (reply == null && heard.isBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Hints.forEach { h ->
                        Text(
                            "\"$h\"", style = MaterialTheme.typography.labelLarge, color = Color(0xFFC9CFD9),
                            modifier = Modifier.clip(CircleShape).background(Color(0x22FFFFFF)).padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("Tap anywhere to close", style = MaterialTheme.typography.labelMedium, color = Muted)
        }
    }
}

/** Understands simple spoken commands and carries them out. Returns what to say back. */
object VoiceCommands {
    suspend fun handle(context: Context, raw: String, scope: CoroutineScope, onOpenTab: (Tab) -> Unit): String {
        val text = raw.lowercase(Locale.ROOT).trim().removeSuffix(".")
        val s = BalenoApp.repo.prefs.current
        fun after(vararg prefixes: String): String? =
            prefixes.firstNotNullOfOrNull { p -> if (text.startsWith("$p ")) text.removePrefix("$p ").trim() else null }

        after("navigate to", "navigate", "take me to", "drive to", "go to", "directions to")?.let { dest ->
            return when (dest) {
                "home" -> if (s.homeAddress.isBlank()) "Set your home address in Settings first." else { navigateTo(context, s.homeAddress, "Home"); "Navigating home" }
                "work", "office" -> if (s.workAddress.isBlank()) "Set your work address in Settings first." else { navigateTo(context, s.workAddress, "Work"); "Navigating to work" }
                else -> { navigateTo(context, dest, dest); "Navigating to $dest" }
            }
        }
        if (text == "go home" || text == "take me home") {
            if (s.homeAddress.isBlank()) return "Set your home address in Settings first."
            navigateTo(context, s.homeAddress, "Home"); return "Navigating home"
        }
        if (listOf("petrol", "fuel", "gas station", "cng").any { text.contains(it) } && listOf("find", "nearest", "nearby", "where").any { text.contains(it) }) {
            searchNearby(context, "petrol pump"); return "Finding petrol pumps nearby"
        }
        if (text.contains("read") && (text.contains("message") || text.contains("notification"))) {
            val n = PhoneAnnouncer.unreadMessages().size
            if (n == 0) return "You have no unread messages."
            scope.launch { delay(1_800); PhoneAnnouncer.readAll() }
            return "Reading $n ${if (n == 1) "message" else "messages"}"
        }
        after("call", "phone", "dial")?.let { who ->
            if (!PhoneLink.connected) return "Connect Baleno Phone Link on your phone to call by name."
            val found = PhoneLink.lookupContact(who) ?: return "I couldn't find $who in your contacts."
            placeCall(context, found.second)
            return "Calling ${found.first}"
        }
        when (text) {
            "pause", "stop", "stop music", "pause music" -> { playPause(context); return "Paused" }
            "resume", "play", "play music", "continue" -> { playPause(context); return "Playing" }
            "next", "next song", "skip", "next track" -> { next(context); return "Next song" }
            "previous", "previous song", "go back", "last song" -> { previous(context); return "Previous song" }
        }
        after("play")?.let { raw ->
            // "play Varoon Forever on YT music" → song "Varoon Forever", app YouTube Music.
            val appWords = mapOf(
                "on yt music" to YT_MUSIC, "on youtube music" to YT_MUSIC, "on you tube music" to YT_MUSIC,
                "on youtube" to YT_MUSIC, "on spotify" to "com.spotify.music",
            )
            val hit = appWords.entries.firstOrNull { raw.endsWith(it.key) }
            val q = hit?.let { raw.removeSuffix(it.key).trim() } ?: raw
            val app = voicePlay(context, q, hit?.value) ?: return "No music app found."
            return "Playing $q on $app"
        }
        if (text.contains("volume")) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val up = text.contains("up") || text.contains("increase") || text.contains("louder")
            repeat(2) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0) }
            return if (up) "Volume up" else "Volume down"
        }
        val tabWords = mapOf(
            "map" to Tab.Map, "music" to Tab.Media, "media" to Tab.Media, "phone" to Tab.Phone, "notifications" to Tab.Phone,
            "car" to Tab.Car, "trips" to Tab.Car, "service" to Tab.Car, "fuel" to Tab.Car, "settings" to Tab.Settings, "home" to Tab.Home,
        )
        if (text.startsWith("open ") || text.startsWith("show ")) {
            val target = text.substringAfter(' ')
            tabWords.entries.firstOrNull { target.contains(it.key) }?.let { onOpenTab(it.value); return "Opening ${it.key}" }
        }
        if (text.contains("time")) return "It's ${Fmt.clock(System.currentTimeMillis())}"
        if (text.contains("weather") || text.contains("temperature")) {
            val w = Weather.now.value ?: return "Weather isn't available yet."
            return "It's ${w.tempC} degrees and ${w.description.lowercase(Locale.ROOT)}, high of ${w.maxC}."
        }
        return "Sorry, I didn't get that. Try: navigate home, play Arijit Singh, read my messages, or call Mom."
    }

    /** Calls through the head unit's phone app (Bluetooth hands-free); dial pad if calling isn't allowed. */
    private fun placeCall(context: Context, number: String) {
        val uri = Uri.parse("tel:" + number.filter { it.isDigit() || it == '+' })
        val canCall = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val intent = Intent(if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}
