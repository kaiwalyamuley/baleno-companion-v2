package com.baleno.companion.util

import android.content.Context
import android.location.Geocoder
import android.location.Location
import androidx.compose.ui.graphics.Color
import com.baleno.companion.data.Repository
import com.baleno.companion.data.distanceKm
import com.baleno.companion.data.durationMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.math.roundToInt

/** "Your office commute averaged 24 min this week, 3 min faster than last week. Best time to leave: 8:40." */
data class CommuteInsight(
    val place: String,
    val thisWeekMin: Int?,
    val lastWeekMin: Int?,
    val bestLeave: String?,
    val samples: Int,
) {
    val headline: String
        get() {
            val tw = thisWeekMin
            val lw = lastWeekMin
            val first = when {
                tw != null -> "Your $place commute averaged $tw min this week"
                lw != null -> "Your $place commute averaged $lw min last week"
                else -> "Your $place commute: $samples drives logged"
            }
            val diff = if (tw != null && lw != null) {
                val d = lw - tw
                when {
                    d > 0 -> ", $d min faster than last week."
                    d < 0 -> ", ${-d} min slower than last week."
                    else -> ", same as last week."
                }
            } else "."
            return first + diff
        }
    val tip: String? get() = bestLeave?.let { "Best time to leave: $it" }
}

object Insights {
    private const val CLUSTER_M = 400f

    /**
     * Learns your weekday-morning destination (the office) from your own trips and summarises the
     * commute. Needs at least 3 weekday-morning drives to the same place in the last 5 weeks.
     */
    suspend fun commute(context: Context, repo: Repository, now: Long = System.currentTimeMillis()): CommuteInsight? =
        withContext(Dispatchers.IO) {
            val since = now - 35L * 86_400_000L
            val trips = repo.trips.first().filter { it.startTime >= since && it.endTime != null && it.distanceKm >= 2.0 }
            if (trips.size < 3) return@withContext null
            val ends = repo.db.points().tripEnds(since).associateBy { it.tripId }
            val morning = trips.filter { t ->
                val c = Calendar.getInstance().apply { timeInMillis = t.startTime }
                val dow = c.get(Calendar.DAY_OF_WEEK)
                val h = c.get(Calendar.HOUR_OF_DAY)
                dow != Calendar.SATURDAY && dow != Calendar.SUNDAY && h in 6..11 && ends[t.id] != null
            }
            if (morning.size < 3) return@withContext null

            // Most common morning destination.
            data class C(var lat: Double, var lon: Double, val ids: MutableList<Long>)
            val clusters = mutableListOf<C>()
            val d = FloatArray(1)
            for (t in morning) {
                val e = ends[t.id] ?: continue
                val hit = clusters.firstOrNull { Location.distanceBetween(it.lat, it.lon, e.lat, e.lon, d); d[0] < CLUSTER_M }
                if (hit == null) clusters += C(e.lat, e.lon, mutableListOf(t.id)) else hit.ids += t.id
            }
            val office = clusters.maxByOrNull { it.ids.size }?.takeIf { it.ids.size >= 3 } ?: return@withContext null
            val commutes = morning.filter { it.id in office.ids }
            fun avgMin(from: Long, to: Long) = commutes.filter { it.startTime in from until to }
                .map { it.durationMs() / 60_000.0 }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
            val week = 7L * 86_400_000L

            // Departure time (15-min buckets) with the shortest average drive, at least 2 samples.
            val best = commutes.groupBy { t ->
                val c = Calendar.getInstance().apply { timeInMillis = t.startTime }
                c.get(Calendar.HOUR_OF_DAY) * 60 + (c.get(Calendar.MINUTE) / 15) * 15
            }.filter { it.value.size >= 2 }
                .minByOrNull { (_, v) -> v.map { it.durationMs() }.average() }
                ?.key?.let { "%d:%02d".format(it / 60, it % 60) }

            CommuteInsight(
                place = placeName(context, office.lat, office.lon),
                thisWeekMin = avgMin(now - week, now + 1),
                lastWeekMin = avgMin(now - 2 * week, now - week),
                bestLeave = best,
                samples = commutes.size,
            )
        }

    @Suppress("DEPRECATION")
    private fun placeName(context: Context, lat: Double, lon: Double): String = runCatching {
        if (!Geocoder.isPresent()) return@runCatching null
        Geocoder(context).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { it.subLocality ?: it.locality }
    }.getOrNull()?.let { "$it office" } ?: "office"
}

/**
 * Theme by time and weather: a warm amber glow around sunset/sunrise, cool blue in rain, and a deep,
 * dim black after midnight. Returns the glow colour (null = theme accent) and its strength.
 */
object Mood {
    fun of(now: Long, weatherCode: Int?, lat: Double?, lon: Double?): Pair<Color?, Float> {
        val h = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        if (h in 0..4) return Color(0xFF2B3A55) to 0.45f
        if (weatherCode != null && (weatherCode in 51..67 || weatherCode in 80..82 || weatherCode in 95..99)) {
            return Color(0xFF3B82F6) to 1f
        }
        if (lat != null && lon != null) {
            DayNight.sunriseSunset(lat, lon, now)?.let { (rise, set) ->
                val window = 45 * 60_000L
                if (kotlin.math.abs(now - set) < window || kotlin.math.abs(now - rise) < window) return Color(0xFFFF9A3C) to 1.1f
            }
        }
        return null to 1f
    }
}
