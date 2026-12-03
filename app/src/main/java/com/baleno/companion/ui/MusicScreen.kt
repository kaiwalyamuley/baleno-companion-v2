package com.baleno.companion.ui

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.baleno.companion.BalenoApp
import com.baleno.companion.BuildConfig
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Accent2
import com.baleno.companion.ui.theme.AccentBrush
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Rajdhani
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MusicApp(val pkg: String, val label: String, val icon: ImageBitmap?)

private const val SPOTIFY = "com.spotify.music"
internal const val YT_MUSIC = "com.google.android.apps.youtube.music"

private val KnownMusicApps = listOf(
    SPOTIFY to "Spotify",
    YT_MUSIC to "YT Music",
    "com.jio.media.jiobeats" to "JioSaavn",
    "com.gaana" to "Gaana",
    "com.bsbportal.music" to "Wynk",
    "com.amazon.mp3" to "Amazon Music",
    "com.apple.android.music" to "Apple Music",
)

private val QuickPicks = listOf(
    "Liked Songs", "Daily Mix", "Top Hits India", "Bollywood Romance", "Arijit Singh",
    "Lo-fi Chill", "Punjabi Hits", "Road Trip", "Retro Hindi", "Devotional",
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun MusicScreen() {
    val context = LocalContext.current
    val repo = BalenoApp.repo
    val settings by repo.settings.collectAsState()
    val ui = rememberMusicUi()
    val apps by produceState(emptyList<MusicApp>()) { value = withContext(Dispatchers.IO) { findMusicApps(context) } }
    var query by rememberSaveable { mutableStateOf("") }

    // Default music app: your choice, else YouTube Music, else the first installed.
    val preferred = apps.firstOrNull { it.pkg == settings.musicApp.ifBlank { YT_MUSIC } } ?: apps.firstOrNull()
    val recent = settings.recentMusic.split('\n').filter { it.isNotBlank() }

    fun play(text: String, app: MusicApp?) {
        val q = text.trim()
        if (q.isEmpty()) return
        if (app == null) {
            Toast.makeText(context, "No music app found. Install Spotify or YouTube Music.", Toast.LENGTH_LONG).show()
            return
        }
        repo.prefs.update { s ->
            val list = (listOf(q) + s.recentMusic.split('\n')).filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(8)
            s.copy(recentMusic = list.joinToString("\n"))
        }
        playFromSearch(context, app, q, settings.musicReturn)
    }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        // ── Big now playing ──
        Panel(Modifier.weight(1f).fillMaxHeight(), padding = 18.dp) {
            val t = ui.track
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                ArtBox(t?.art, ui.playing, Modifier.size(210.dp))
            }
            Spacer(Modifier.height(10.dp))
            BoardLabel((t?.appName ?: "Music").uppercase())
            Text(
                t?.title ?: if (ui.playing) "Playing" else "Nothing playing",
                fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 28.sp, maxLines = 1,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
            )
            Text(
                t?.artist?.takeIf { it.isNotBlank() } ?: when {
                    BuildConfig.MEDIA_ACCESS && !ui.access -> "Allow notification access for song names"
                    !BuildConfig.MEDIA_ACCESS && t == null && ui.playing -> "Spotify: Settings → Device broadcast status ON. Other apps: Full edition"
                    else -> " "
                },
                color = Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            if (t != null) TrackProgress(t)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                RoundControl(Icons.Filled.SkipPrevious, 56) { previous(context) }
                RoundControl(if (ui.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, 72, filled = true) { playPause(context) }
                RoundControl(Icons.Filled.SkipNext, 56) { next(context) }
            }
            Spacer(Modifier.height(12.dp))
            VolumeRow(ui.am, ui.now)
        }

        // ── Search, picks, apps ──
        Column(
            Modifier.weight(1.15f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ReturnPermissionHint(Modifier.fillMaxWidth())
            if (settings.lyrics) LyricsPanel(ui.track, Modifier.fillMaxWidth())
            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                BoardLabel("SEARCH & PLAY")
                var typing by remember { mutableStateOf(false) }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; typing = true },
                    placeholder = { Text("Song, artist, album or playlist") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { typing = false; play(query, preferred) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                // Suggestions as you type: your recent searches first, then YouTube's suggestions.
                val online by produceState(emptyList<String>(), query, typing) {
                    value = emptyList()
                    if (typing && query.trim().length >= 2) {
                        kotlinx.coroutines.delay(300)
                        value = com.baleno.companion.util.Suggest.music(query)
                    }
                }
                val fromRecent = if (typing && query.isNotBlank()) recent.filter { it.contains(query.trim(), true) }.take(3) else emptyList()
                val suggestions = (fromRecent + online).distinctBy { it.lowercase() }
                    .filter { !it.equals(query.trim(), true) }.take(6)
                SuggestionList(
                    items = if (typing) suggestions else emptyList(),
                    label = { it },
                    icon = { if (it in fromRecent) Icons.Filled.History else Icons.Filled.Search },
                ) { pick ->
                    query = pick
                    typing = false
                    play(pick, preferred)
                }
                val spotify = apps.firstOrNull { it.pkg == SPOTIFY }
                val yt = apps.firstOrNull { it.pkg == YT_MUSIC }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (spotify != null) PlayOnButton(spotify, Modifier.weight(1f)) { play(query, spotify) }
                    if (yt != null) PlayOnButton(yt, Modifier.weight(1f)) { play(query, yt) }
                    if (spotify == null && yt == null && preferred != null) PlayOnButton(preferred, Modifier.weight(1f)) { play(query, preferred) }
                }
                if (apps.isEmpty()) {
                    Text("No music apps found. Install Spotify or YouTube Music from the Play Store.", color = Muted, style = MaterialTheme.typography.labelMedium)
                }
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                BoardLabel("QUICK PICKS" + (preferred?.let { " · ON ${it.label.uppercase()}" } ?: ""))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickPicks.forEach { pick -> PickChip(pick, null) { play(pick, preferred) } }
                }
            }

            if (recent.isNotEmpty()) {
                Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                    BoardLabel("RECENT")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        recent.forEach { r -> PickChip(r, Icons.Filled.History) { play(r, preferred) } }
                    }
                }
            }

            if (apps.isNotEmpty()) {
                Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                    BoardLabel("MUSIC APPS · TAP TO SET DEFAULT")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        apps.forEach { app ->
                            AppTile(app, selected = app.pkg == preferred?.pkg) {
                                repo.prefs.update { it.copy(musicApp = app.pkg) }
                            }
                        }
                    }
                    if (preferred != null) {
                        BigButton("Open ${preferred.label}", Icons.Filled.MusicNote, Modifier.fillMaxWidth()) {
                            context.packageManager.getLaunchIntentForPackage(preferred.pkg)?.let { startSafely(context, it) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundControl(icon: ImageVector, sizeDp: Int, filled: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier
            .pressable(onClick)
            .size(sizeDp.dp)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(AccentBrush) else Modifier.background(p.chip)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) com.baleno.companion.ui.theme.OnAccent else p.text, modifier = Modifier.size((sizeDp * 0.5f).dp))
    }
}

@Composable
private fun PlayOnButton(app: MusicApp, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .pressable(onClick)
            .clip(RoundedCornerShape(16.dp))
            .background(AccentBrush)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        app.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(24.dp).clip(CircleShape)) }
        Spacer(Modifier.width(8.dp))
        Text("Play on ${app.label}", color = com.baleno.companion.ui.theme.OnAccent, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun PickChip(text: String, icon: ImageVector?, onClick: () -> Unit) {
    Row(
        Modifier
            .pressable(onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(GlassFill)
            .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun AppTile(app: MusicApp, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .pressable(onClick)
            .width(88.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(if (selected) 2.dp else 1.dp, if (selected) Accent else LocalPalette.current.borderTop, RoundedCornerShape(16.dp))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (app.icon != null) Image(app.icon, contentDescription = app.label, modifier = Modifier.size(44.dp))
        else Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Accent2, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(4.dp))
        Text(app.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Suppress("DEPRECATION")
private fun findMusicApps(context: Context): List<MusicApp> {
    val pm = context.packageManager
    val searchCapable = runCatching {
        pm.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH), 0).map { it.activityInfo.packageName }
    }.getOrDefault(emptyList())
    val installedKnown = KnownMusicApps.map { it.first }.filter { pkg ->
        runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)
    }
    return (installedKnown + searchCapable)
        .distinct()
        .filter { it != context.packageName }
        .mapNotNull { pkg ->
            runCatching {
                val info = pm.getApplicationInfo(pkg, 0)
                MusicApp(
                    pkg = pkg,
                    label = KnownMusicApps.firstOrNull { it.first == pkg }?.second ?: pm.getApplicationLabel(info).toString(),
                    icon = runCatching { pm.getApplicationIcon(info).toBitmap(96, 96).asImageBitmap() }.getOrNull(),
                )
            }.getOrNull()
        }
}

/** For the voice assistant: play [query] in your preferred music app. Returns the app's name, or null. */
internal fun voicePlay(context: Context, query: String, pkg: String? = null): String? {
    val s = com.baleno.companion.BalenoApp.repo.prefs.current
    val apps = findMusicApps(context)
    val app = (pkg?.let { p -> apps.firstOrNull { it.pkg == p } })
        ?: apps.firstOrNull { it.pkg == s.musicApp.ifBlank { YT_MUSIC } } ?: apps.firstOrNull() ?: return null
    playFromSearch(context, app, query, s.musicReturn)
    return app.label
}

/**
 * Asks the app to find and play [query] (Android's "play from search", as used by Google
 * Assistant). Optionally brings the dashboard back once playback has started.
 */
private fun playFromSearch(context: Context, app: MusicApp, query: String, comeBack: Boolean) {
    val appCtx = context.applicationContext
    val handler = Handler(Looper.getMainLooper())
    val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    val before = com.baleno.companion.media.NowPlaying.controllerFor(app.pkg)?.metadata?.description?.title?.toString()

    // YouTube Music only *searches* when asked to "play from search". So find the exact song and
    // open YouTube Music on it (music.youtube.com/watch?v=…), which starts playing right away.
    if (app.pkg == YT_MUSIC && query.isNotBlank()) {
        Toast.makeText(context, "Finding \"$query\"…", Toast.LENGTH_SHORT).show()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            val id = com.baleno.companion.media.YouTubeLookup.firstVideoId(query)
            if (id != null) {
                val watch = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://music.youtube.com/watch?v=$id"))
                    .setPackage(YT_MUSIC).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { appCtx.startActivity(watch) }.isSuccess) {
                    Toast.makeText(appCtx, "Playing \"$query\" on YouTube Music", Toast.LENGTH_SHORT).show()
                    if (comeBack) returnWhenPlaying(appCtx, handler, am)
                    return@launch
                }
            }
            Toast.makeText(appCtx, "Couldn't find the exact song (network?). Opening YouTube Music search.", Toast.LENGTH_LONG).show()
            openAndPlay(appCtx, app, query, comeBack, handler, am)
        }
        return
    }

    // 1) Best: ask the app's own media session to play it in the background (no screen switch).
    val controller = com.baleno.companion.media.NowPlaying.controllerFor(app.pkg)
    if (controller != null && runCatching { controller.transportControls.playFromSearch(query, android.os.Bundle()) }.isSuccess) {
        Toast.makeText(context, "Playing \"$query\" on ${app.label}", Toast.LENGTH_SHORT).show()
        // If the app ignored it (nothing changed after 3 s), fall back to opening the app.
        handler.postDelayed({
            val now = controller.metadata?.description?.title?.toString()
            val playing = controller.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
            if (!(playing && now != before)) openAndPlay(appCtx, app, query, comeBack, handler, am)
        }, 3_000)
        return
    }
    openAndPlay(appCtx, app, query, comeBack, handler, am)
}

/** Opens the app with "play from search" (as Google Assistant does) and comes back once music plays. */
private fun openAndPlay(context: Context, app: MusicApp, query: String, comeBack: Boolean, handler: Handler, am: android.media.AudioManager) {
    val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
        .setPackage(app.pkg)
        .putExtra(SearchManager.QUERY, query)
        .putExtra("android.intent.extra.START_PLAYBACK", true)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
        Toast.makeText(context, "Playing \"$query\" on ${app.label}", Toast.LENGTH_SHORT).show()
    } catch (e: ActivityNotFoundException) {
        // App doesn't support play-from-search: just open it.
        context.packageManager.getLaunchIntentForPackage(app.pkg)?.let { startSafely(context, it) }
        Toast.makeText(context, "Search for \"$query\" in ${app.label}", Toast.LENGTH_LONG).show()
        return
    }
    if (comeBack) returnWhenPlaying(context, handler, am)
}

/**
 * Comes back to the dashboard as soon as music is actually playing (checked every ½ s for up to
 * 20 s), so if the app only shows results you stay there to tap a song.
 *
 * Android 10+ only lets a background app bring itself to the front within a few seconds of opening
 * another app, or always when it may "display over other apps"; returning quickly keeps us inside
 * that window, and the permission (Settings → Music) makes it reliable.
 */
private fun returnWhenPlaying(context: Context, handler: Handler, am: android.media.AudioManager) {
    val started = android.os.SystemClock.elapsedRealtime()
    fun back() = runCatching {
        context.startActivity(
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }
    val check = object : Runnable {
        override fun run() {
            when {
                am.isMusicActive -> handler.postDelayed({ back() }, 600)   // a moment for the song to settle
                android.os.SystemClock.elapsedRealtime() - started < 20_000 -> handler.postDelayed(this, 500)
            }
        }
    }
    handler.postDelayed(check, 1_000)
}

/** True when Baleno may bring itself back to the front from the background ("Display over other apps"). */
internal fun canReturnFromBackground(context: Context): Boolean =
    android.os.Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(context)

/** Starts music hands-free in your default app: resume via the media session, else open it and play. */
internal fun startDefaultMusic(context: Context) {
    val s = com.baleno.companion.BalenoApp.repo.prefs.current
    val am = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    if (am.isMusicActive) return
    val pkg = s.musicApp.ifBlank { YT_MUSIC }
    // 1) Resume the last player through its session, or a media "play" key.
    val c = com.baleno.companion.media.NowPlaying.controllerFor(pkg) ?: com.baleno.companion.media.NowPlaying.anyController()
    if (c != null) runCatching { c.transportControls.play() }
    else {
        runCatching {
            am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
            am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
        }
    }
    // 2) Still silent after 3 s: open the app and ask it to play (empty search = "play some music").
    Handler(Looper.getMainLooper()).postDelayed({
        if (!am.isMusicActive) {
            val app = findMusicApps(context).firstOrNull { it.pkg == pkg } ?: findMusicApps(context).firstOrNull() ?: return@postDelayed
            openAndPlay(context.applicationContext, app, "", comeBack = true, handler = Handler(Looper.getMainLooper()), am = am)
        }
    }, 3_000)
}
