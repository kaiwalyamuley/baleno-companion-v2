package com.baleno.companion.util

import com.baleno.companion.tracking.Gps
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** Day/night from real sunrise and sunset at the car's location (falls back to 06:30–18:30). */
object DayNight {

    fun isDay(now: Long = System.currentTimeMillis()): Boolean {
        val h = Gps.health.value
        val lat = h.lat
        val lon = h.lon
        if (lat != null && lon != null) {
            val times = sunriseSunset(lat, lon, now)
            if (times != null) return now in times.first until times.second
        }
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val minutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return minutes in (6 * 60 + 30) until (18 * 60 + 30)
    }

    /** Sunrise and sunset (epoch millis) for the local date of [now]. Null in polar day/night. */
    fun sunriseSunset(lat: Double, lon: Double, now: Long): Pair<Long, Long>? {
        val local = Calendar.getInstance().apply { timeInMillis = now }
        val dayOfYear = local.get(Calendar.DAY_OF_YEAR)
        val rise = utcHour(true, dayOfYear, lat, lon) ?: return null
        val set = utcHour(false, dayOfYear, lat, lon) ?: return null
        val utcMidnight = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
        }.timeInMillis
        var riseMs = utcMidnight + (rise * 3_600_000).toLong()
        var setMs = utcMidnight + (set * 3_600_000).toLong()
        // Keep both on the local calendar day (matters far from UTC).
        val dayStart = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val day = 86_400_000L
        while (riseMs < dayStart) riseMs += day
        while (riseMs >= dayStart + day) riseMs -= day
        while (setMs < dayStart) setMs += day
        while (setMs >= dayStart + day) setMs -= day
        return if (setMs > riseMs) riseMs to setMs else null
    }

    // Classic "Almanac for Computers" sunrise equation, official zenith 90.833°.
    private fun utcHour(rising: Boolean, dayOfYear: Int, lat: Double, lon: Double): Double? {
        val lngHour = lon / 15.0
        val t = dayOfYear + ((if (rising) 6.0 else 18.0) - lngHour) / 24.0
        val m = 0.9856 * t - 3.289
        val l = norm(m + 1.916 * sinD(m) + 0.020 * sinD(2 * m) + 282.634, 360.0)
        var ra = norm(Math.toDegrees(atan(0.91764 * tanD(l))), 360.0)
        ra += floor(l / 90.0) * 90.0 - floor(ra / 90.0) * 90.0
        ra /= 15.0
        val sinDec = 0.39782 * sinD(l)
        val cosDec = cos(asin(sinDec))
        val cosH = (cosD(90.833) - sinDec * sinD(lat)) / (cosDec * cosD(lat))
        if (cosH > 1 || cosH < -1) return null
        val h = (if (rising) 360.0 - Math.toDegrees(acos(cosH)) else Math.toDegrees(acos(cosH))) / 15.0
        val localT = h + ra - 0.06571 * t - 6.622
        return norm(localT - lngHour, 24.0)
    }

    private fun sinD(d: Double) = sin(Math.toRadians(d))
    private fun cosD(d: Double) = cos(Math.toRadians(d))
    private fun tanD(d: Double) = tan(Math.toRadians(d))
    private fun norm(v: Double, range: Double) = ((v % range) + range) % range
}
