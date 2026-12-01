package com.baleno.companion.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.baleno.companion.BalenoApp
import com.baleno.companion.tracking.Live
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.util.Weather
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Calendar

/** A context-aware music suggestion: title shown, search query played. */
data class MusicSuggestion(val title: String, val why: String, val query: String)

object SmartMusic {
    val suggestion = MutableStateFlow<MusicSuggestion?>(null)

    /** Picks a mix for the moment the drive starts. */
    fun forDriveStart(now: Long = System.currentTimeMillis()): MusicSuggestion {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val h = c.get(Calendar.HOUR_OF_DAY)
        val weekday = c.get(Calendar.DAY_OF_WEEK).let { it != Calendar.SATURDAY && it != Calendar.SUNDAY }
        val code = Weather.now.value?.code
        val rain = code != null && (code in 51..67 || code in 80..82 || code in 95..99)
        return when {
            h >= 22 || h < 5 -> MusicSuggestion("Calm night drive", "It's late", "calm night drive acoustic")
            rain -> MusicSuggestion("Rainy day mix", "It's raining", "rainy day calm songs")
            weekday && h in 6..10 -> MusicSuggestion("Morning commute mix", "Good morning", "morning commute feel good")
            weekday && h in 17..20 -> MusicSuggestion("Evening unwind mix", "Heading home", "evening drive relaxing")
            else -> MusicSuggestion("Drive mix", "Have a good drive", "road trip drive songs")
        }
    }

    val highway = MusicSuggestion("Highway mix", "Open road ahead", "highway road trip upbeat")
}

/** Watches for drive starts and highway stretches; offers one suggestion each (if music isn't on). */
@Composable
fun SmartMusicWatcher() {
    val settings by BalenoApp.repo.settings.collectAsState()
    val live by Live.status.collectAsState()
    val musicOn = rememberMusicActive()
    var offeredTrip by remember { mutableStateOf<Long?>(null) }
    var highwayTrip by remember { mutableStateOf<Long?>(null) }
    val trip = live.tripId
    LaunchedEffect(trip, settings.smartMusic, settings.autoMusic) {
        if (trip != null && trip != offeredTrip && settings.smartMusic && !settings.autoMusic) {
            delay(15_000)
            offeredTrip = trip
            if (!musicOn) SmartMusic.suggestion.value = SmartMusic.forDriveStart()
        }
    }
    val fast = live.gpsFix && live.speedKmh > 75
    LaunchedEffect(fast, trip) {
        if (fast && trip != null && highwayTrip != trip && settings.smartMusic) {
            delay(120_000)   // sustained for two minutes
            highwayTrip = trip
            SmartMusic.suggestion.value = SmartMusic.highway
        }
    }
    val s by SmartMusic.suggestion.collectAsState()
    LaunchedEffect(s) { if (s != null) { delay(20_000); SmartMusic.suggestion.value = null } }
}

private object AutoMusicState { var startedForTrip: Long? = null }

/**
 * Auto-start music: once per drive, the first time you pass 20 km/h with nothing playing, set a
 * low volume and start your default music app (YouTube Music unless you chose another).
 */
@Composable
fun AutoMusicWatcher() {
    val context = LocalContext.current
    val settings by BalenoApp.repo.settings.collectAsState()
    val live by Live.status.collectAsState()
    val trip = live.tripId
    val moving = live.gpsFix && live.speedKmh > 20
    LaunchedEffect(moving, trip, settings.autoMusic) {
        if (!settings.autoMusic || !moving || trip == null || AutoMusicState.startedForTrip == trip) return@LaunchedEffect
        AutoMusicState.startedForTrip = trip
        val am = context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        if (am.isMusicActive) return@LaunchedEffect
        runCatching {
            val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
            val target = (max * settings.autoMusicVolume).toInt().coerceIn(1, max)
            am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, target, 0)
        }
        startDefaultMusic(context)
    }
}

@Composable
fun MusicSuggestionCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val s by SmartMusic.suggestion.collectAsState()
    AnimatedVisibility(
        visible = s != null,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier,
    ) {
        val sug = s ?: return@AnimatedVisibility
        val p = LocalPalette.current
        Row(
            Modifier.clip(RoundedCornerShape(22.dp))
                .background(if (p.dark) Color(0xF0161A22) else Color(0xF0FFFFFF))
                .border(1.dp, p.borderTop, RoundedCornerShape(22.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(sug.why, style = MaterialTheme.typography.labelMedium, color = Muted)
                Text(sug.title + "?", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(18.dp))
            PillButton("Play", primary = true) {
                SmartMusic.suggestion.value = null
                val app = voicePlay(context, sug.query)
                if (app == null) Toast.makeText(context, "No music app found", Toast.LENGTH_SHORT).show()
            }
            Spacer(Modifier.width(8.dp))
            PillButton("No thanks") { SmartMusic.suggestion.value = null }
        }
    }
}
