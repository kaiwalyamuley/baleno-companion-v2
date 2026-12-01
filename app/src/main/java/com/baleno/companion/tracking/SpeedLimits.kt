package com.baleno.companion.tracking

import android.location.Location
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * The speed limit of the road you're on, from OpenStreetMap "maxspeed" tags. Downloads roads with
 * a limit within 1.5 km once (refreshed after ~1 km of driving) and matches your position to the
 * nearest one locally, so it costs very little data. Coverage depends on OSM mappers.
 */
object SpeedLimits {
    private const val TAG = "SpeedLimits"
    private const val RADIUS_M = 1_500
    private const val REFETCH_M = 1_000f
    private const val MATCH_M = 25.0

    private class Way(val limit: Int, val lats: DoubleArray, val lons: DoubleArray)

    @Volatile private var ways: List<Way> = emptyList()
    @Volatile private var center: Location? = null
    @Volatile private var fetching = false
    private var lastAttempt = 0L

    /** Current road's limit (km/h), or null when unknown. */
    fun limitAt(loc: Location, scope: CoroutineScope): Int? {
        maybeFetch(loc, scope)
        val list = ways
        if (list.isEmpty()) return null
        val k = cos(Math.toRadians(loc.latitude))
        var best: Way? = null
        var bestD = MATCH_M
        for (w in list) {
            for (i in 0 until w.lats.size - 1) {
                val d = segDistM(loc.latitude, loc.longitude, w.lats[i], w.lons[i], w.lats[i + 1], w.lons[i + 1], k)
                if (d < bestD) { bestD = d; best = w }
            }
        }
        return best?.limit
    }

    private fun segDistM(py: Double, px: Double, ay: Double, ax: Double, by: Double, bx: Double, k: Double): Double {
        // Equirectangular projection around the point (accurate at these distances).
        val m = 111_320.0
        val x = (px - ax) * k * m; val y = (py - ay) * m
        val dx = (bx - ax) * k * m; val dy = (by - ay) * m
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else ((x * dx + y * dy) / len2).coerceIn(0.0, 1.0)
        val ex = x - t * dx; val ey = y - t * dy
        return sqrt(ex * ex + ey * ey)
    }

    private fun maybeFetch(loc: Location, scope: CoroutineScope) {
        val c = center
        val now = System.currentTimeMillis()
        if (fetching || (c != null && c.distanceTo(loc) < REFETCH_M) || now - lastAttempt < 60_000) return
        fetching = true
        lastAttempt = now
        scope.launch(Dispatchers.IO) {
            try {
                download(loc.latitude, loc.longitude)?.let { ways = it; center = Location(loc) }
            } finally {
                fetching = false
            }
        }
    }

    private fun parse(maxspeed: String): Int? {
        val digits = maxspeed.takeWhile { it.isDigit() }
        val v = digits.toIntOrNull() ?: return null
        return if (maxspeed.contains("mph")) (v * 1.609).toInt() else v
    }

    private fun download(lat: Double, lon: Double): List<Way>? = try {
        val q = "[out:json][timeout:25];way(around:$RADIUS_M,$lat,$lon)[\"highway\"][\"maxspeed\"];out geom;"
        val c = URL("https://overpass-api.de/api/interpreter").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.doOutput = true
            c.connectTimeout = 10_000; c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "BalenoCompanion/2 (Android head unit)")
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
            if (c.responseCode !in 200..299) null else {
                val els = JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("elements")
                (0 until (els?.length() ?: 0)).mapNotNull { i ->
                    val e = els!!.getJSONObject(i)
                    val limit = parse(e.optJSONObject("tags")?.optString("maxspeed").orEmpty()) ?: return@mapNotNull null
                    val g = e.optJSONArray("geometry") ?: return@mapNotNull null
                    if (g.length() < 2) return@mapNotNull null
                    Way(limit, DoubleArray(g.length()) { g.getJSONObject(it).getDouble("lat") }, DoubleArray(g.length()) { g.getJSONObject(it).getDouble("lon") })
                }
            }
        } finally { c.disconnect() }
    } catch (e: Exception) {
        Log.i(TAG, "Speed limits unavailable (offline?)", e)
        null
    }
}
