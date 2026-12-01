package com.baleno.companion.media

import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Finds the song's video id so YouTube Music can be opened straight on it
 * (music.youtube.com/watch?v=…), which starts playback instead of only searching.
 *
 * Fast path: YouTube Music's own song search (small JSON, "Songs" filter). Fallback: the normal
 * YouTube results page. Both stop reading at the first match, and the whole lookup gives up
 * after 8 seconds, so a slow network can't leave you waiting. Only the search text is sent.
 */
object YouTubeLookup {
    private const val TAG = "YouTubeLookup"
    private val cache = LruCache<String, String>(50)
    private val plain = Regex("\"videoId\"\\s*:\\s*\"([A-Za-z0-9_-]{11})\"")
    private val escaped = Regex("\\\\x22videoId\\\\x22:\\\\x22([A-Za-z0-9_-]{11})\\\\x22")
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

    suspend fun firstVideoId(query: String): String? {
        val q = query.trim()
        if (q.isEmpty()) return null
        cache.get(q.lowercase())?.let { return it }
        val id = withTimeoutOrNull(8_000) {
            withContext(Dispatchers.IO) { musicSearch(q) ?: webSearch(q) }
        }
        if (id != null) cache.put(q.lowercase(), id)
        return id
    }

    /** YouTube Music search limited to songs. */
    private fun musicSearch(q: String): String? = runCatching {
        val c = URL("https://music.youtube.com/youtubei/v1/search?prettyPrint=false").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.doOutput = true
            c.connectTimeout = 4_000; c.readTimeout = 5_000
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Origin", "https://music.youtube.com")
            val body = JSONObject()
                .put("context", JSONObject().put("client", JSONObject()
                    .put("clientName", "WEB_REMIX").put("clientVersion", "1.20240520.01.00").put("hl", "en").put("gl", "IN")))
                .put("query", q)
                .put("params", "EgWKAQIIAWoKEAkQBRAKEAMQBA==")   // "Songs" filter
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode !in 200..299) null else firstMatch(c, plain)
        } finally { c.disconnect() }
    }.onFailure { Log.i(TAG, "music search failed", it) }.getOrNull()

    /** Normal YouTube results page (desktop layout keeps ids as plain JSON). */
    private fun webSearch(q: String): String? = runCatching {
        val c = URL("https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8")).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 4_000; c.readTimeout = 5_000
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept-Language", "en-IN,en;q=0.9")
            if (c.responseCode !in 200..299) null else firstMatch(c, plain, escaped)
        } finally { c.disconnect() }
    }.onFailure { Log.i(TAG, "web search failed", it) }.getOrNull()

    /** Reads the response in chunks and stops at the first id (no need to download the whole page). */
    private fun firstMatch(c: HttpURLConnection, vararg patterns: Regex): String? {
        val reader = InputStreamReader(c.inputStream, Charsets.UTF_8)
        val buf = CharArray(16_384)
        val sb = StringBuilder()
        var total = 0
        val deadline = System.currentTimeMillis() + 7_000
        while (total < 3_000_000 && System.currentTimeMillis() < deadline) {
            val n = reader.read(buf)
            if (n < 0) break
            sb.append(buf, 0, n)
            total += n
            for (p in patterns) p.find(sb)?.let { return it.groupValues[1] }
            // Keep only the tail so the buffer stays small while still matching across chunks.
            if (sb.length > 200_000) sb.delete(0, sb.length - 200)
        }
        return null
    }
}
