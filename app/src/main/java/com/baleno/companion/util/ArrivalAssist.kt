package com.baleno.companion.util

import android.content.Context
import android.location.Geocoder
import android.location.Location
import com.baleno.companion.data.Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.math.abs

data class ArrivalSuggestion(val lat: Double, val lon: Double, val label: String, val times: Int)

/**
 * BMW-style arrival assist: looks at where your past trips ended when they started around this
 * time of day (weekdays and weekends separately) and suggests the most frequent place.
 * Everything is computed on the head unit from your own trip log.
 */
object ArrivalAssist {
    private const val CLUSTER_M = 350f
    private const val MIN_AWAY_M = 800f
    private const val WINDOW_MIN = 90

    suspend fun suggest(context: Context, repo: Repository, lat: Double, lon: Double, now: Long): ArrivalSuggestion? =
        withContext(Dispatchers.IO) {
            val since = now - 60L * 86_400_000L
            val trips = repo.trips.first().filter { it.startTime >= since && it.endTime != null }.associateBy { it.id }
            if (trips.size < 2) return@withContext null
            val nowCal = Calendar.getInstance().apply { timeInMillis = now }
            val nowMin = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)
            val weekend = nowCal.isWeekend()

            val ends = repo.db.points().tripEnds(since).filter { p ->
                val t = trips[p.tripId] ?: return@filter false
                val c = Calendar.getInstance().apply { timeInMillis = t.startTime }
                val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
                val diff = abs(m - nowMin).let { minOf(it, 1440 - it) }
                diff <= WINDOW_MIN && c.isWeekend() == weekend
            }
            // Greedy clustering of trip end points.
            data class Cluster(var lat: Double, var lon: Double, var n: Int)
            val clusters = mutableListOf<Cluster>()
            val d = FloatArray(1)
            for (p in ends) {
                val hit = clusters.firstOrNull {
                    Location.distanceBetween(it.lat, it.lon, p.lat, p.lon, d); d[0] < CLUSTER_M
                }
                if (hit == null) clusters += Cluster(p.lat, p.lon, 1)
                else {
                    hit.lat = (hit.lat * hit.n + p.lat) / (hit.n + 1)
                    hit.lon = (hit.lon * hit.n + p.lon) / (hit.n + 1)
                    hit.n++
                }
            }
            val best = clusters.filter {
                Location.distanceBetween(it.lat, it.lon, lat, lon, d); d[0] > MIN_AWAY_M
            }.filter { it.n >= 2 }.maxByOrNull { it.n } ?: return@withContext null
            ArrivalSuggestion(best.lat, best.lon, placeName(context, best.lat, best.lon), best.n)
        }

    private fun Calendar.isWeekend() = get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }

    @Suppress("DEPRECATION")
    private fun placeName(context: Context, lat: Double, lon: Double): String = runCatching {
        if (!Geocoder.isPresent()) return@runCatching null
        Geocoder(context).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { a ->
            a.subLocality ?: a.thoroughfare ?: a.featureName ?: a.locality
        }
    }.getOrNull() ?: "your usual place"
}
