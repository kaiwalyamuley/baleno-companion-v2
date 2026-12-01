package com.baleno.companion.util

import android.content.Context
import android.location.Geocoder
import com.baleno.companion.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Place search: the head unit's geocoder first, then OpenStreetMap's Nominatim. */
object Geo {
    data class Place(val lat: Double, val lon: Double, val name: String)

    private val userAgent = "BalenoCompanion/${BuildConfig.VERSION_NAME} (personal car head-unit app)"

    suspend fun search(context: Context, query: String): Place? = withContext(Dispatchers.IO) {
        systemGeocoder(context, query) ?: runCatching { nominatim(query) }.getOrNull()
    }

    private fun systemGeocoder(context: Context, query: String): Place? {
        if (!Geocoder.isPresent()) return null
        return runCatching {
            @Suppress("DEPRECATION")
            Geocoder(context).getFromLocationName(query, 1)?.firstOrNull()?.let {
                Place(it.latitude, it.longitude, it.getAddressLine(0) ?: query)
            }
        }.getOrNull()
    }

    // One request per search, as Nominatim's usage policy asks; identified by a clear User-Agent.
    private fun nominatim(query: String): Place? {
        val url = URL(
            "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&countrycodes=in&q=" +
                URLEncoder.encode(query, "UTF-8")
        )
        val c = url.openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", userAgent)
        c.connectTimeout = 8_000
        c.readTimeout = 8_000
        try {
            if (c.responseCode != 200) return null
            val arr = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
            if (arr.length() == 0) return null
            val o = arr.getJSONObject(0)
            return Place(o.getString("lat").toDouble(), o.getString("lon").toDouble(), o.optString("display_name", query))
        } finally {
            c.disconnect()
        }
    }
}
