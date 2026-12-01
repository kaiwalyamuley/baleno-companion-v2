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
import kotlin.math.abs

/**
 * Speed cameras and speed breakers ahead, from free OpenStreetMap data (Overpass API).
 * Downloads points around you once (cameras 20 km, breakers 6 km) and again after ~5 km of
 * driving, so it keeps working through short signal gaps. Coverage depends on OSM mappers.
 */
object RoadAlerts {
    private const val TAG = "RoadAlerts"
    private const val CAMERA_RADIUS_M = 20_000
    private const val BUMP_RADIUS_M = 6_000
    private const val REFETCH_AFTER_M = 5_000f
    private const val RETRY_MS = 3 * 60_000L

    enum class Kind(val label: String, val warnM: Float) { CAMERA("Speed camera", 450f), BUMP("Speed breaker", 160f) }
    data class Poi(val id: Long, val kind: Kind, val lat: Double, val lon: Double, val maxSpeed: Int?)

    @Volatile private var pois: List<Poi> = emptyList()
    @Volatile private var fetchCenter: Location? = null
    @Volatile private var fetching = false
    private var lastAttempt = 0L
    private val alerted = HashMap<Long, Long>()

    /** Refresh the local list if we've moved far enough (runs in the background). */
    fun maybeFetch(scope: CoroutineScope, loc: Location) {
        val c = fetchCenter
        val now = System.currentTimeMillis()
        if (fetching || (c != null && c.distanceTo(loc) < REFETCH_AFTER_M) || now - lastAttempt < RETRY_MS) return
        fetching = true
        lastAttempt = now
        scope.launch(Dispatchers.IO) {
            try {
                val list = download(loc.latitude, loc.longitude)
                if (list != null) {
                    pois = list
                    fetchCenter = Location(loc)
                    Log.i(TAG, "Loaded ${list.size} road alerts")
                }
            } finally {
                fetching = false
            }
        }
    }

    /**
     * Returns the nearest camera/breaker ahead within warning distance that we haven't announced
     * in the last few minutes, with its distance. [bearing] = direction of travel.
     */
    fun check(loc: Location, bearing: Float?, kmh: Double): Pair<Poi, Float>? {
        if (kmh < 12 || bearing == null) return null
        val now = System.currentTimeMillis()
        val hit = FloatArray(2)
        var best: Pair<Poi, Float>? = null
        for (p in pois) {
            Location.distanceBetween(loc.latitude, loc.longitude, p.lat, p.lon, hit)
            val d = hit[0]
            if (d > p.kind.warnM) continue
            val diff = abs(((hit[1] - bearing + 540f) % 360f) - 180f)
            if (diff > 35f) continue                         // not ahead of us
            if ((alerted[p.id] ?: 0L) > now - 4 * 60_000L) continue
            if (best == null || d < best.second) best = p to d
        }
        best?.let { alerted[it.first.id] = now }
        if (alerted.size > 200) alerted.entries.removeAll { it.value < now - 10 * 60_000L }
        return best
    }

    private fun download(lat: Double, lon: Double): List<Poi>? = try {
        val q = """
            [out:json][timeout:25];
            (
              node["highway"="speed_camera"](around:$CAMERA_RADIUS_M,$lat,$lon);
              node["enforcement"="maxspeed"](around:$CAMERA_RADIUS_M,$lat,$lon);
              node["traffic_calming"~"^(bump|hump|table|cushion|yes)$"](around:$BUMP_RADIUS_M,$lat,$lon);
            );
            out body;
        """.trimIndent()
        val c = URL("https://overpass-api.de/api/interpreter").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 10_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "BalenoCompanion/1.0 (Android head unit)")
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
            if (c.responseCode !in 200..299) null
            else {
                val els = JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("elements")
                (0 until (els?.length() ?: 0)).mapNotNull { i ->
                    val e = els!!.getJSONObject(i)
                    val tags = e.optJSONObject("tags") ?: return@mapNotNull null
                    val kind = if (tags.has("traffic_calming") && !tags.has("highway")) Kind.BUMP else Kind.CAMERA
                    Poi(
                        e.getLong("id"), kind, e.getDouble("lat"), e.getDouble("lon"),
                        tags.optString("maxspeed").filter { it.isDigit() }.toIntOrNull(),
                    )
                }
            }
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        Log.i(TAG, "Overpass download failed (offline?)", e)
        null
    }
}
