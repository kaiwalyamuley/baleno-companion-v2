package com.baleno.companion.util

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Search-as-you-type suggestions:
 *  - music: YouTube's public autocomplete (the same list YouTube shows), only the typed text is sent;
 *  - places: Photon (komoot), a free OpenStreetMap autocomplete service, biased to your location.
 */
object Suggest {
    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 5_000; c.readTimeout = 6_000
            c.setRequestProperty("User-Agent", "BalenoCompanion/2 (Android head unit)")
            if (c.responseCode in 200..299) c.inputStream.bufferedReader().readText() else null
        } finally { c.disconnect() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    suspend fun music(query: String): List<String> = withContext(Dispatchers.IO) {
        if (query.trim().length < 2) return@withContext emptyList()
        runCatching {
            val body = get("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=en&q=${enc(query.trim())}") ?: return@runCatching emptyList()
            val arr = JSONArray(body).getJSONArray(1)
            (0 until arr.length()).map { arr.getString(it) }.take(6)
        }.onFailure { Log.i("Suggest", "music suggestions failed", it) }.getOrDefault(emptyList())
    }

    suspend fun places(query: String, lat: Double?, lon: Double?): List<Geo.Place> = withContext(Dispatchers.IO) {
        if (query.trim().length < 3) return@withContext emptyList()
        runCatching {
            val bias = if (lat != null && lon != null) String.format(Locale.US, "&lat=%.4f&lon=%.4f", lat, lon) else ""
            val body = get("https://photon.komoot.io/api/?limit=6&lang=en&q=${enc(query.trim())}$bias") ?: return@runCatching emptyList()
            val features = JSONObject(body).optJSONArray("features") ?: return@runCatching emptyList()
            (0 until features.length()).mapNotNull { i ->
                val f = features.getJSONObject(i)
                val coords = f.getJSONObject("geometry").getJSONArray("coordinates")
                val p = f.getJSONObject("properties")
                val name = p.optString("name").ifBlank { p.optString("street") }
                if (name.isBlank()) return@mapNotNull null
                val where = listOf(p.optString("district"), p.optString("city"), p.optString("state"))
                    .filter { it.isNotBlank() && it != name }.distinct().take(2).joinToString(", ")
                Geo.Place(coords.getDouble(1), coords.getDouble(0), if (where.isBlank()) name else "$name, $where")
            }.distinctBy { it.name }
        }.onFailure { Log.i("Suggest", "place suggestions failed", it) }.getOrDefault(emptyList())
    }
}
