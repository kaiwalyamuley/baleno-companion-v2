package com.baleno.companion.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.media.Lyrics
import com.baleno.companion.media.SongDetails
import com.baleno.companion.media.Track
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Muted

/**
 * Lyrics for the current song: the current line large, the next line dimmed, moving with the
 * music when the player shares its position; plain lyrics scroll slowly otherwise. Album · year above.
 */
@Composable
fun LyricsPanel(track: Track?, modifier: Modifier = Modifier) {
    val details by produceState<SongDetails?>(null, track?.title, track?.artist) {
        value = null
        val t = track ?: return@produceState
        value = runCatching { Lyrics.find(t.title, t.artist, t.durationMs) }.getOrNull()
    }
    val now by rememberNow(500)
    Panel(modifier, padding = 16.dp, spacing = 6.dp) {
        val d = details
        Row {
            BoardLabel("LYRICS", Modifier.weight(1f))
            d?.let { info ->
                val sub = listOfNotNull(info.album, info.year).joinToString(" · ")
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelMedium, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        when {
            track == null -> Text("Lyrics appear here when a song is playing.", color = Muted)
            d == null || d.lines.isEmpty() -> Text("No lyrics found for this song.", color = Muted)
            else -> {
                val lines = d.lines
                val idx = if (d.synced && track.positionMs >= 0) {
                    val pos = track.currentPositionMs(SystemClock.elapsedRealtime()) + 300
                    lines.indexOfLast { it.timeMs <= pos }.coerceAtLeast(0)
                } else {
                    // Unsynced: step through lines every 4 s as a gentle scroll.
                    ((now / 4_000) % lines.size).toInt()
                }
                Column(Modifier.heightIn(min = 96.dp)) {
                    AnimatedContent(
                        targetState = idx,
                        transitionSpec = { (slideInVertically(tween(350)) { it / 2 } + fadeIn(tween(350))) togetherWith (slideOutVertically(tween(250)) { -it / 2 } + fadeOut(tween(200))) },
                        label = "lyric",
                    ) { i ->
                        Column {
                            Text(
                                lines[i].text.ifBlank { "♪" }, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
                                color = Accent, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(4.dp))
                            lines.getOrNull(i + 1)?.let { next ->
                                Text(next.text, fontSize = 18.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (!d.synced) Text("Lyrics aren't timed for this song or player", style = MaterialTheme.typography.labelMedium, color = Muted)
            }
        }
    }
}
