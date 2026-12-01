package com.baleno.companion.util

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class WeatherNow(val tempC: Int, val code: Int, val isDay: Boolean, val maxC: Int, val minC: Int, val rainChance: Int, val at: Long) {
    val description: String get() = when (code) {
        0 -> "Clear"
        1, 2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67, in 80..82 -> "Rain"
        in 71..77, 85, 86 -> "Snow"
        in 95..99 -> "Thunderstorm"
        else -> "—"
    }
}

/** Current weather from Open-Meteo (free, no key). Location is rounded to ~1 km before sending. */
object Weather {
    private const val REFRESH_MS = 30 * 60_000L
    val now = MutableStateFlow<WeatherNow?>(null)
    private var fetching = false

    suspend fun refreshIfStale(lat: Double, lon: Double) {
        val cur = now.value
        if (fetching || (cur != null && System.currentTimeMillis() - cur.at < REFRESH_MS)) return
        fetching = true
        try {
            withContext(Dispatchers.IO) { fetch(lat, lon) }?.let { now.value = it }
        } finally {
            fetching = false
        }
    }

    private fun fetch(lat: Double, lon: Double): WeatherNow? = try {
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f" +
                "&current=temperature_2m,weather_code,is_day" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&forecast_days=1&timezone=auto",
            lat, lon,
        )
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 10_000
            if (c.responseCode !in 200..299) null else {
                val j = JSONObject(c.inputStream.bufferedReader().readText())
                val cur = j.getJSONObject("current")
                val daily = j.getJSONObject("daily")
                WeatherNow(
                    tempC = Math.round(cur.getDouble("temperature_2m")).toInt(),
                    code = cur.getInt("weather_code"),
                    isDay = cur.optInt("is_day", 1) == 1,
                    maxC = Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0)).toInt(),
                    minC = Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0)).toInt(),
                    rainChance = daily.optJSONArray("precipitation_probability_max")?.optInt(0, 0) ?: 0,
                    at = System.currentTimeMillis(),
                )
            }
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        Log.i("Weather", "Weather unavailable", e)
        null
    }
}
