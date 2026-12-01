package com.baleno.companion.tracking

import kotlinx.coroutines.flow.MutableStateFlow

/** Snapshot of what is happening right now, shown on the home screen. */
data class LiveStatus(
    val tracking: Boolean = false,
    val gpsFix: Boolean = false,
    val speedKmh: Double = 0.0,
    val overspeed: Boolean = false,
    val tripId: Long? = null,
    val tripStart: Long? = null,
    val tripDistanceM: Double = 0.0,
    val tripMaxKmh: Double = 0.0,
    val harshBrakes: Int = 0,
    val harshAccels: Int = 0,
    val overspeedEvents: Int = 0,
    /** Direction of travel in degrees (0 = north), when moving fast enough to know it. */
    val bearing: Float? = null,
    /** e.g. "Speed camera in 300 m · limit 60", shown for a few seconds. */
    val roadAlert: String? = null,
    /** Eco trainer tip, shown for a few seconds. */
    val ecoTip: String? = null,
    val ecoEvents: Int = 0,
    /** Smoothed acceleration (m/s²), for the ambient light. */
    val accelMs2: Double = 0.0,
    val tripMovingMs: Long = 0,
    /** Limit in force (road's when known, else your setting); 0 = not published yet. */
    val limitKmh: Int = 0,
    /** True when [limitKmh] comes from the road (OpenStreetMap). */
    val roadLimit: Boolean = false,
)

/** Limit to show on gauges: the live one, or your setting before the first GPS fix. */
fun LiveStatus.limitOr(setting: Int): Int = if (limitKmh > 0) limitKmh else setting

/** Live drive score for the current trip, same formula as a finished trip's score. */
val LiveStatus.driveScore: Int
    get() {
        val per10Km = maxOf(tripDistanceM / 1000.0, 1.0) / 10.0
        val penalty = (harshBrakes * 6 + harshAccels * 4 + overspeedEvents * 3) / per10Km
        return (100 - penalty).toInt().coerceIn(0, 100)
    }

object Live {
    val status = MutableStateFlow(LiveStatus())
}
