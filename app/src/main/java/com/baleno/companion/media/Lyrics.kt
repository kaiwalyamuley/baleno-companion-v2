package com.baleno.companion.media

import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One timed lyric line (time in ms). */
data class LyricLine(val timeMs: Long, val text: String)

/** Lyrics (synced when available) and album details for a song. */
data class SongDetails(
    val lines: List<LyricLine>,     // synced: real times; plain: timeMs = -1
    val synced: Boolean,
    val album: String?,
    val year: String?,
)

/**
 * Lyrics from LRCLIB (free, open lyrics database, no key) and album/year from Apple's public
 * iTunes search. Only the song title and artist are sent. Cached for the session.
 */
object Lyrics {
    private const val TAG = "Lyrics"
    private val cache = LruCache<String, Holder>(30)
    private class Holder(val d: SongDetails?)

    suspend fun find(title: String, artist: String, durationMs: Long): SongDetails? {
        if (title.isBlank()) return null
        val key = "${artist.lowercase()}|${title.lowercase()}"
        cache.get(key)?.let { return it.d }
        val d = withContext(Dispatchers.IO) { fetch(title, artist, durationMs) }
        cache.put(key, Holder(d))
        return d
    }

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 7_000; c.readTimeout = 9_000
            c.setRequestProperty("User-Agent", "BalenoCompanion/2 (https://github.com/kaiwalyamuley/baleno-companion-v2)")
            if (c.responseCode in 200..299) c.inputStream.bufferedReader().readText() else null
        } finally { c.disconnect() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun fetch(title: String, artist: String, durationMs: Long): SongDetails? = try {
        // 1) LRCLIB exact match, 2) LRCLIB search.
        val base = "https://lrclib.net/api"
        val exact = get("$base/get?track_name=${enc(title)}&artist_name=${enc(artist)}" +
            if (durationMs > 0) "&duration=${durationMs / 1000}" else "")?.let { JSONObject(it) }
        val obj = exact ?: get("$base/search?track_name=${enc(title)}&artist_name=${enc(artist)}")
            ?.let { JSONArray(it).optJSONObject(0) }

        val syncedText = obj?.optString("syncedLyrics").orEmpty()
        val plainText = obj?.optString("plainLyrics").orEmpty()
        val lines = when {
            syncedText.isNotBlank() && syncedText != "null" -> parseLrc(syncedText)
            plainText.isNotBlank() && plainText != "null" -> plainText.lines().filter { it.isNotBlank() }.map { LyricLine(-1, it.trim()) }
            else -> emptyList()
        }
        // Album and year from iTunes.
        val it = get("https://itunes.apple.com/search?media=music&entity=song&limit=1&term=${enc("$title $artist")}")
            ?.let { s -> JSONObject(s).optJSONArray("results")?.optJSONObject(0) }
        val album = obj?.optString("albumName")?.takeIf { s -> s.isNotBlank() && s != "null" } ?: it?.optString("collectionName")?.takeIf { s -> s.isNotBlank() }
        val year = it?.optString("releaseDate")?.take(4)?.takeIf { s -> s.length == 4 }
        if (lines.isEmpty() && album == null) null
        else SongDetails(lines, synced = lines.firstOrNull()?.timeMs?.let { t -> t >= 0 } == true, album = album, year = year)
    } catch (e: Exception) {
        Log.i(TAG, "No lyrics for $title", e)
        null
    }

    private val tag = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]")

    private fun parseLrc(text: String): List<LyricLine> = text.lines().flatMap { line ->
        val stamps = tag.findAll(line).toList()
        if (stamps.isEmpty()) return@flatMap emptyList()
        val words = line.replace(tag, "").trim()
        stamps.map { m ->
            val min = m.groupValues[1].toLong()
            val sec = m.groupValues[2].toLong()
            val frac = m.groupValues[3].let { f -> if (f.isEmpty()) 0L else (f + "00").take(3).toLong() }
            LyricLine(min * 60_000 + sec * 1_000 + frac, words)
        }
    }.sortedBy { it.timeMs }
}
