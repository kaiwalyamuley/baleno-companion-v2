package com.baleno.companion.media

import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Finds the YouTube video for a search ("Varoon Forever") so YouTube Music can be opened straight
 * on that song (music.youtube.com/watch?v=…), which starts playback, instead of only showing
 * search results. Uses YouTube's normal search page; only the search text is sent.
 */
object YouTubeLookup {
    private val cache = LruCache<String, String>(50)
    private val idPattern = Regex("\"videoId\":\"([A-Za-z0-9_-]{11})\"")

    suspend fun firstVideoId(query: String): String? {
        val q = query.trim()
        if (q.isEmpty()) return null
        cache.get(q.lowercase())?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = URL("https://www.youtube.com/results?search_query=" + URLEncoder.encode("$q song", "UTF-8"))
                val c = url.openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 6_000; c.readTimeout = 8_000
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36")
                    c.setRequestProperty("Accept-Language", "en-IN,en;q=0.9")
                    if (c.responseCode !in 200..299) null
                    else idPattern.find(c.inputStream.bufferedReader().readText())?.groupValues?.get(1)
                } finally { c.disconnect() }
            }.onFailure { Log.i("YouTubeLookup", "lookup failed", it) }.getOrNull()?.also { cache.put(q.lowercase(), it) }
        }
    }
}
