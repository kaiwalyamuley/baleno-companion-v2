package com.baleno.companion.tracking

import kotlinx.coroutines.flow.MutableStateFlow

/** Everything needed to explain why GPS is or isn't working, shown in the GPS status screen. */
data class GpsHealth(
    val serviceRunning: Boolean = false,
    val gpsPresent: Boolean = true,
    val gpsEnabled: Boolean = false,
    val providers: List<String> = emptyList(),
    /** Satellites the chip lists (includes ones it only *expects* overhead, with no signal). */
    val satellitesInView: Int = 0,
    /** Satellites actually being received (signal > 0 dB-Hz). 0 here = antenna / reception problem. */
    val satellitesHeard: Int = 0,
    val satellitesUsed: Int = 0,
    /** Strongest signal in dB-Hz. Good: > 30. Weak: < 20. */
    val bestSignalDb: Float = 0f,
    val lastFixTime: Long = 0,
    val lastAccuracyM: Float? = null,
    val lastProvider: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
)

object Gps {
    val health = MutableStateFlow(GpsHealth())
}
