package com.baleno.companion.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Where something happened during a trip: "brake" or "accel" (harsh), shown on the replay map. */
@Entity(tableName = "trip_events", indices = [Index("tripId")])
data class TripEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val time: Long,
    val lat: Double,
    val lon: Double,
    val type: String,
)

/** One drive. Written to the database every few seconds while driving, so a power cut loses almost nothing. */
@Entity(tableName = "trips")
data class Trip(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTime: Long,
    val endTime: Long? = null,
    val distanceM: Double = 0.0,
    val maxSpeedKmh: Double = 0.0,
    val movingTimeMs: Long = 0,
    val idleTimeMs: Long = 0,
    val harshBrakes: Int = 0,
    val harshAccels: Int = 0,
    val overspeedEvents: Int = 0,
    /** Eco trainer: wasteful moments (aggressive acceleration, late braking, long idling, high speed). */
    @ColumnInfo(defaultValue = "0") val ecoEvents: Int = 0,
    // ── Trip journal (v4) ──
    /** Auto name, e.g. "Home → Office". */
    val title: String? = null,
    val note: String? = null,
    @ColumnInfo(defaultValue = "0") val starred: Boolean = false,
    /** Weather when the trip started, e.g. "27° Partly cloudy". */
    val weather: String? = null,
    /** Songs played, newline-separated. */
    val songs: String? = null,
)

/** 0–100 eco score: penalises wasteful moments per 10 km and idling. */
val Trip.ecoScore: Int
    get() {
        val per10Km = maxOf(distanceKm, 1.0) / 10.0
        val idleRatio = idleTimeMs.toDouble() / maxOf(movingTimeMs + idleTimeMs, 1L)
        return (100 - ecoEvents * 5 / per10Km - idleRatio * 30).toInt().coerceIn(0, 100)
    }

/** One "Mark done" in the service planner. */
@Entity(tableName = "service_log")
data class ServiceRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemName: String,
    val time: Long,
    val odometerKm: Double,
)

val Trip.distanceKm: Double get() = distanceM / 1000.0

fun Trip.durationMs(now: Long = System.currentTimeMillis()): Long = (endTime ?: now) - startTime

val Trip.avgSpeedKmh: Double
    get() = if (movingTimeMs > 0) distanceKm / (movingTimeMs / 3_600_000.0) else 0.0

/** 0–100. Penalises harsh events per 10 km plus a little for idling. */
val Trip.score: Int
    get() {
        val per10Km = maxOf(distanceKm, 1.0) / 10.0
        val eventPenalty = (harshBrakes * 6 + harshAccels * 4 + overspeedEvents * 3) / per10Km
        val idleRatio = idleTimeMs.toDouble() / maxOf(movingTimeMs + idleTimeMs, 1L)
        return (100 - eventPenalty - idleRatio * 20).toInt().coerceIn(0, 100)
    }

@Entity(
    tableName = "track_points",
    foreignKeys = [ForeignKey(
        entity = Trip::class,
        parentColumns = ["id"],
        childColumns = ["tripId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("tripId")],
)
data class TrackPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val time: Long,
    val lat: Double,
    val lon: Double,
    val speedKmh: Double,
    val accuracyM: Float?,
)

@Entity(tableName = "maintenance")
data class MaintenanceItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val intervalKm: Int?,
    val intervalDays: Int?,
    val lastDoneKm: Double? = null,
    val lastDoneDate: Long? = null,
)

@Entity(tableName = "fuel")
data class FuelEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,
    val odometerKm: Double,
    val litres: Double,
    val pricePerLitre: Double,
    val fullTank: Boolean,
) {
    val total: Double get() = litres * pricePerLitre
}
