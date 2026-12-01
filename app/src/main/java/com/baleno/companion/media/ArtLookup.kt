package com.baleno.companion.media

import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Album art for players that only share the song name (Standard edition, Spotify broadcasts,
 * head-unit players). Looks the song up in Apple's public iTunes Search API (no key, no account).
 * Only the title and artist are sent. Results are cached for the session.
 */
object ArtLookup {
    private const val TAG = "ArtLookup"
    private val cache = LruCache<String, Result>(40)

    private class Result(val art: ImageBitmap?)

    suspend fun find(title: String, artist: String): ImageBitmap? {
        if (title.isBlank()) return null
        val key = "${artist.lowercase()}|${title.lowercase()}"
        cache.get(key)?.let { return it.art }
        val art = withContext(Dispatchers.IO) { fetch(clean(title), clean(artist)) }
        cache.put(key, Result(art))
        return art
    }

    /** Drops "(feat. …)", "- Remastered 2011" and similar noise that hurts matching. */
    private fun clean(s: String) = s
        .replace(Regex("\\s*[(\\[][^)\\]]*(feat|ft\\.|remaster|version|edit|live|from)[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+-\\s+.*(remaster|version|edit|live).*$", RegexOption.IGNORE_CASE), "")
        .trim()

    private fun fetch(title: String, artist: String): ImageBitmap? = try {
        val term = URLEncoder.encode("$title $artist".trim(), "UTF-8")
        val json = get("https://itunes.apple.com/search?media=music&entity=song&limit=1&term=$term")?.let { String(it) }
        val small = json?.let { JSONObject(it).optJSONArray("results")?.optJSONObject(0)?.optString("artworkUrl100") }
        if (small.isNullOrBlank()) null
        else get(small.replace("100x100bb", "600x600bb"))?.let { bytes ->
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
    } catch (e: Exception) {
        Log.i(TAG, "No art for $title", e)
        null
    }

    private fun get(url: String): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 6_000
            c.readTimeout = 8_000
            c.setRequestProperty("User-Agent", "BalenoCompanion/1.0 (Android head unit)")
            if (c.responseCode in 200..299) c.inputStream.use { it.readBytes() } else null
        } finally {
            c.disconnect()
        }
    }
}
