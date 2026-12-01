package com.baleno.companion.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {
    @Insert
    suspend fun insert(trip: Trip): Long

    @Update
    suspend fun update(trip: Trip)

    @Query("SELECT * FROM trips ORDER BY startTime DESC")
    fun observeAll(): Flow<List<Trip>>

    @Query("SELECT * FROM trips WHERE endTime IS NULL")
    suspend fun openTrips(): List<Trip>

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM trips WHERE endTime IS NOT NULL AND distanceM < :minMeters")
    suspend fun deleteTinyFinished(minMeters: Double)
}

@Dao
interface TrackPointDao {
    @Insert
    suspend fun insert(point: TrackPoint)

    @Query("SELECT * FROM track_points WHERE tripId = :tripId ORDER BY time")
    suspend fun forTrip(tripId: Long): List<TrackPoint>

    @Query("SELECT MAX(time) FROM track_points WHERE tripId = :tripId")
    suspend fun lastTime(tripId: Long): Long?

    @Query("DELETE FROM track_points WHERE time < :before")
    suspend fun deleteOlderThan(before: Long)

    /** Last recorded point of every trip since [since] (= where each trip ended). */
    @Query("SELECT * FROM track_points WHERE id IN (SELECT MAX(id) FROM track_points WHERE time >= :since GROUP BY tripId)")
    suspend fun tripEnds(since: Long): List<TrackPoint>
}

@Dao
interface ServiceLogDao {
    @Query("SELECT * FROM service_log ORDER BY time DESC")
    fun observeAll(): Flow<List<ServiceRecord>>

    @Insert
    suspend fun insert(record: ServiceRecord)

    @Delete
    suspend fun delete(record: ServiceRecord)
}

@Dao
interface TripEventDao {
    @Insert
    suspend fun insert(e: TripEvent)

    @Query("SELECT * FROM trip_events WHERE tripId = :tripId ORDER BY time")
    suspend fun forTrip(tripId: Long): List<TripEvent>
}

@Dao
interface MaintenanceDao {
    @Query("SELECT * FROM maintenance ORDER BY name")
    fun observeAll(): Flow<List<MaintenanceItem>>

    @Insert
    suspend fun insert(item: MaintenanceItem): Long

    @Insert
    suspend fun insertAll(items: List<MaintenanceItem>)

    @Update
    suspend fun update(item: MaintenanceItem)

    @Delete
    suspend fun delete(item: MaintenanceItem)
}

@Dao
interface FuelDao {
    @Query("SELECT * FROM fuel ORDER BY time DESC")
    fun observeAll(): Flow<List<FuelEntry>>

    @Insert
    suspend fun insert(entry: FuelEntry): Long

    @Delete
    suspend fun delete(entry: FuelEntry)
}
