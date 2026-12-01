package com.baleno.companion.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Formatting helpers. Call from the main thread only (SimpleDateFormat is not thread-safe). */
object Fmt {
    private val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val date = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
    private val dateTime = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())
    private val dateOnly = SimpleDateFormat("d MMM yyyy", Locale.getDefault())

    fun clock(ms: Long): String = clock.format(Date(ms))
    fun date(ms: Long): String = date.format(Date(ms))
    fun dateTime(ms: Long): String = dateTime.format(Date(ms))
    fun dateOnly(ms: Long): String = dateOnly.format(Date(ms))

    fun km(meters: Double): String =
        if (meters < 1000) "${meters.roundToInt()} m" else String.format(Locale.US, "%.1f km", meters / 1000)

    fun kmValue(km: Double): String = String.format(Locale.US, "%,.0f km", km)

    fun duration(ms: Long): String {
        val totalMin = ms.coerceAtLeast(0) / 60_000
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h > 0) "${h}h ${m.toString().padStart(2, '0')}m" else "$m min"
    }

    fun money(v: Double): String = "₹" + String.format(Locale.US, "%,.0f", v)

    fun num(v: Double, digits: Int = 1): String = String.format(Locale.US, "%.${digits}f", v)
}
