package com.baleno.companion.tracking

import android.content.Context
import android.location.Location
import com.baleno.companion.data.Repository
import com.baleno.companion.data.effectiveSpeedVolume
import com.baleno.companion.data.harshFactor
import kotlinx.coroutines.CoroutineScope
import kotlin.math.roundToInt
import com.baleno.companion.data.TrackPoint
import com.baleno.companion.data.Trip

/**
 * Turns raw GPS fixes into trips. Not thread-safe: the service feeds it events one at a time.
 *
 * - A trip starts after 3 fixes in a row at >= 10 km/h.
 * - It ends after 5 minutes standing still, or 5 minutes with no GPS fix (parked in a basement).
 * - Harsh braking / acceleration come from the change in GPS speed between fixes.
 */
class TripTracker(
    private val repo: Repository,
    private val alerts: Alerts,
    private val context: Context,
    private val scope: CoroutineScope,
) {

    interface Alerts {
        fun overspeed(limitKmh: Int)
        fun breakReminder(minutes: Int)
        fun harsh(braking: Boolean)
        fun roadAlert(camera: Boolean)
        /** Crossed 100 km/h (and every 2 minutes while staying above). */
        fun hundred() {}
        fun nearLimit() {}
    }

    private var roadText: String? = null
    private var roadUntil = 0L
    private var roadLimit: Int? = null
    private var lastLimitCheck = 0L
    private var lastRoadCheckWall = 0L
    private var refNanos = 0L
    private var refSpeedMs = 0.0
    private var smoothAccel = 0.0

    // ── Eco trainer state ──
    private var ecoText: String? = null
    private var ecoUntil = 0L
    private var lastEcoWall = 0L
    private val lastTipByType = HashMap<String, Long>()
    private var gentleAccelSince = 0L
    private var fastSince = 0L
    private var idleTipGiven = false

    /** Shows [text] unless a tip was shown very recently or this type was shown in the last few minutes. */
    private fun tip(type: String, text: String, wall: Long, cooldownMs: Long = 3 * 60_000L): Boolean {
        if (!repo.prefs.current.ecoTips) return false
        if (wall - lastEcoWall < 45_000 || wall - (lastTipByType[type] ?: 0L) < cooldownMs) return false
        lastEcoWall = wall
        lastTipByType[type] = wall
        ecoText = text
        ecoUntil = wall + ECO_TIP_SHOW_MS
        return true
    }

    /**
     * Eco trainer from GPS speed alone (JioMotive holds the OBD port, so no RPM): aggressive
     * acceleration, late braking, gentle long acceleration in low gears (shift up), and high speed.
     */
    private fun ecoCoach(trip: Trip, accel: Double, kmh: Double, wall: Long): Trip {
        var t = trip
        val eco = false   // v2: no drive modes; one balanced set of thresholds
        val hardGo = if (eco) 1.5 else 2.0
        val hardStop = if (eco) -2.2 else -2.8
        when {
            accel >= hardGo && accel < HARSH_ACCEL_MS2 * 1.3 -> {
                t = t.copy(ecoEvents = t.ecoEvents + 1)
                tip("throttle", "Gentle on the throttle: smooth acceleration saves fuel", wall)
            }
            accel <= hardStop && accel > -HARSH_BRAKE_MS2 * 1.3 -> {
                t = t.copy(ecoEvents = t.ecoEvents + 1)
                tip("coast", "Look ahead and coast to the signal instead of braking late", wall)
            }
        }
        // Long, gentle acceleration between 22 and 45 km/h ≈ revving in a low gear.
        if (kmh in 22.0..45.0 && accel in 0.3..1.4) {
            if (gentleAccelSince == 0L) gentleAccelSince = wall
            else if (wall - gentleAccelSince > 6_000) {
                tip("upshift", "Upshift earlier: keep the revs under 2,000", wall)
                gentleAccelSince = 0L
            }
        } else {
            gentleAccelSince = 0L
        }
        val fastLimit = if (eco) 85.0 else 95.0
        if (kmh > fastLimit) {
            if (fastSince == 0L) fastSince = wall
            else if (wall - fastSince > 20_000 && tip("speed", "Above ${fastLimit.toInt() - 5} km/h fuel use climbs fast. Ease back a little", wall, 5 * 60_000L)) {
                t = t.copy(ecoEvents = t.ecoEvents + 1)
            }
        } else {
            fastSince = 0L
        }
        return t
    }

    private fun checkIdleTip(t: Trip, wall: Long) {
        val since = stationarySince
        if (since == null) { idleTipGiven = false; return }
        if (!idleTipGiven && wall - since > 60_000) {
            idleTipGiven = true
            if (tip("idle", "Waiting a while? Switching off after a minute saves fuel", wall)) {
                trip = t.copy(ecoEvents = t.ecoEvents + 1)
            }
        }
    }

    private var trip: Trip? = null
    private var lastFix: Location? = null
    private var lastSpeedMs = 0.0
    private var lastFixWall = 0L
    private var fastFixes = 0
    private var stationarySince: Long? = null
    private var lastSavedPoint: Location? = null
    private var lastPointWall = 0L
    private var lastTripSaveWall = 0L
    private var lastHarshWall = 0L
    private var overspeedActive = false
    private var nearActive = false
    private var lastNearWall = 0L
    private var hundredActive = false
    private var lastHundredWall = 0L
    private var breakReminded = false
    private var unflushedMeters = 0.0
    private var lastBearing: Float? = null

    /** Close trips left open by a power cut, and prune old GPS points. */
    suspend fun recover() {
        val db = repo.db
        for (t in db.trips().openTrips()) {
            val end = db.points().lastTime(t.id) ?: t.startTime
            db.trips().update(t.copy(endTime = end))
        }
        db.trips().deleteTinyFinished(MIN_TRIP_M)
        db.points().deleteOlderThan(System.currentTimeMillis() - POINT_RETENTION_MS)
    }

    suspend fun onFix(loc: Location) {
        val wall = System.currentTimeMillis()
        // Cheap head-unit GPS chips often report accuracy 0 ("unknown"); treat that as usable.
        val acc = if (loc.hasAccuracy() && loc.accuracy > 0f) loc.accuracy else null
        if (acc != null && acc > MAX_ACCURACY_M) {
            publish(kmh = 0.0, fix = false)
            return
        }

        // Road speed limit (OpenStreetMap), checked every few seconds.
        if (repo.prefs.current.roadLimits) {
            if (wall - lastLimitCheck >= 3_000) {
                lastLimitCheck = wall
                roadLimit = SpeedLimits.limitAt(loc, scope)
            }
        } else roadLimit = null

        val prev = lastFix
        val dtS = if (prev != null) (loc.elapsedRealtimeNanos - prev.elapsedRealtimeNanos) / 1e9 else 0.0
        val speedMs = when {
            loc.hasSpeed() -> loc.speed.toDouble()
            prev != null && dtS > 0 -> prev.distanceTo(loc) / dtS
            else -> 0.0
        }
        val rawKmh = speedMs * 3.6
        val kmh = if (rawKmh < STILL_KMH) 0.0 else rawKmh   // hide GPS jitter while parked

        var t = trip
        if (t == null) {
            fastFixes = if (kmh >= START_KMH) fastFixes + 1 else 0
            if (fastFixes >= START_FIXES) t = startTrip(wall)
        }

        if (t != null) {
            if (prev != null && dtS > 0 && dtS <= MAX_GAP_S) {
                val ms = (dtS * 1000).toLong()
                val moving = kmh > MOVING_KMH
                t = if (moving) t.copy(movingTimeMs = t.movingTimeMs + ms) else t.copy(idleTimeMs = t.idleTimeMs + ms)
                if (moving) {
                    val d = prev.distanceTo(loc).toDouble()
                    if (d < MAX_JUMP_M && (acc == null || acc <= DISTANCE_ACCURACY_M)) {
                        t = t.copy(distanceM = t.distanceM + d)
                        unflushedMeters += d
                    }
                }
                // Measure acceleration over ~1 s, whatever the GPS rate (1–10 fixes per second).
                val refAge = (loc.elapsedRealtimeNanos - refNanos) / 1e9
                var accelWindowS = 0.0
                var refSpeedUsed = 0.0
                if (refNanos == 0L || refAge > 3.0 || refAge < 0) {
                    refNanos = loc.elapsedRealtimeNanos; refSpeedMs = speedMs
                } else if (refAge >= 1.0) {
                    accelWindowS = refAge; refSpeedUsed = refSpeedMs
                    refNanos = loc.elapsedRealtimeNanos; refSpeedMs = speedMs
                }
                if (accelWindowS > 0) {
                    val a = (speedMs - refSpeedUsed) / accelWindowS
                    smoothAccel = smoothAccel * 0.5 + a * 0.5
                    t = ecoCoach(t, a, kmh, wall)
                }
                val factor = repo.prefs.current.harshFactor
                if (accelWindowS > 0 && wall - lastHarshWall > HARSH_COOLDOWN_MS) {
                    val accel = (speedMs - refSpeedUsed) / accelWindowS
                    val harshOn = repo.prefs.current.harshAlerts
                    if (accel <= -HARSH_BRAKE_MS2 * factor) {
                        t = t.copy(harshBrakes = t.harshBrakes + 1); lastHarshWall = wall
                        if (harshOn) alerts.harsh(braking = true)
                        recordEvent(t.id, loc, "brake", wall)
                    } else if (accel >= HARSH_ACCEL_MS2 * factor) {
                        t = t.copy(harshAccels = t.harshAccels + 1); lastHarshWall = wall
                        if (harshOn) alerts.harsh(braking = false)
                        recordEvent(t.id, loc, "accel", wall)
                    }
                }
            }
            if (kmh > t.maxSpeedKmh) t = t.copy(maxSpeedKmh = kmh)

            val limit = effectiveLimit()
            if (!overspeedActive && kmh > limit + 2) {
                overspeedActive = true
                t = t.copy(overspeedEvents = t.overspeedEvents + 1)
                alerts.overspeed(limit)
            } else if (overspeedActive && kmh < limit - 3) {
                overspeedActive = false
            }
            // Heads-up 5 km/h before the limit: once per approach, at most once a minute.
            if (repo.prefs.current.nearLimitChime && !overspeedActive && !nearActive && kmh >= limit - 5 && kmh <= limit + 2 && wall - lastNearWall > 60_000) {
                nearActive = true; lastNearWall = wall
                alerts.nearLimit()
            } else if (nearActive && kmh < limit - 10) {
                nearActive = false
            }
            // 100+ chime: on crossing 100 km/h, repeated every 2 minutes while above it.
            if (repo.prefs.current.hundredChime && kmh >= 100 && (!hundredActive || wall - lastHundredWall > 120_000)) {
                hundredActive = true; lastHundredWall = wall
                alerts.hundred()
            } else if (hundredActive && kmh < 95) {
                hundredActive = false
            }

            trip = t
            maybeSavePoint(t, loc, kmh, wall)

            if (kmh < MOVING_KMH) {
                if (stationarySince == null) stationarySince = wall
            } else {
                stationarySince = null
            }
            checkTimers(wall)
            if (trip != null && wall - lastTripSaveWall >= TRIP_SAVE_MS) saveTrip()
        }

        lastFix = loc
        lastSpeedMs = speedMs
        lastFixWall = wall
        if (loc.hasBearing() && kmh > 5) lastBearing = loc.bearing

        val s = repo.prefs.current
        SpeedVolume.onSpeed(context, kmh, s.effectiveSpeedVolume)
        // Long idle during a trip (checked here and in onTick).
        trip?.let { checkIdleTip(it, wall) }
        if (s.roadAlerts && wall - lastRoadCheckWall >= 1_000) {
            lastRoadCheckWall = wall
            RoadAlerts.maybeFetch(scope, loc)
            RoadAlerts.check(loc, lastBearing, kmh)?.let { (poi, d) ->
                val metres = ((d / 10f).roundToInt() * 10).coerceAtLeast(10)
                roadText = "${poi.kind.label} in $metres m" + (poi.maxSpeed?.let { " · limit $it" } ?: "")
                roadUntil = wall + ROAD_ALERT_SHOW_MS
                alerts.roadAlert(camera = poi.kind == RoadAlerts.Kind.CAMERA)
            }
        }
        publish(kmh, fix = true)
    }

    /** Called every ~15 s even without GPS, so trips still end when the signal is gone. */
    suspend fun onTick() {
        val wall = System.currentTimeMillis()
        if (trip != null && lastFixWall > 0 && wall - lastFixWall > NO_FIX_END_MS) {
            endTrip(lastFixWall)
        } else {
            checkTimers(wall)
        }
        if (wall - lastFixWall > NO_FIX_DISPLAY_MS) publish(kmh = 0.0, fix = false)
    }

    /** User stopped logging: close the current trip cleanly. */
    suspend fun finish() {
        if (trip != null) endTrip(System.currentTimeMillis())
        SpeedVolume.restore(context)
        Live.status.value = LiveStatus(tracking = false)
    }

    private suspend fun checkTimers(wall: Long) {
        val t = trip ?: return
        val since = stationarySince
        if (since != null && wall - since >= STOP_END_MS) {
            endTrip(since)
            return
        }
        val mins = repo.prefs.current.breakReminderMin
        if (mins > 0 && !breakReminded && wall - t.startTime >= mins * 60_000L) {
            breakReminded = true
            alerts.breakReminder(mins)
        }
    }

    private suspend fun startTrip(wall: Long): Trip {
        // Trip journal: weather at the start; songs are collected from now on.
        val w = com.baleno.companion.util.Weather.now.value
        com.baleno.companion.util.Journal.takeSongs()
        val fresh = Trip(startTime = wall, weather = w?.let { "${it.tempC}° ${it.description}" })
        val saved = fresh.copy(id = repo.db.trips().insert(fresh))
        trip = saved
        stationarySince = null
        breakReminded = false
        overspeedActive = false
        hundredActive = false; nearActive = false
        lastSavedPoint = null
        lastTripSaveWall = wall
        return saved
    }

    private suspend fun saveTrip() {
        val t = trip ?: return
        repo.db.trips().update(t)
        flushMeters()
        lastTripSaveWall = System.currentTimeMillis()
    }

    private fun flushMeters() {
        if (unflushedMeters <= 0) return
        val m = unflushedMeters
        unflushedMeters = 0.0
        repo.prefs.update { it.copy(gpsTotalM = it.gpsTotalM + m) }
    }

    private suspend fun endTrip(endTime: Long) {
        val t = trip ?: return
        trip = null
        stationarySince = null
        fastFixes = 0
        var done = t.copy(endTime = endTime)
        if (done.distanceM < MIN_TRIP_M) {
            repo.db.trips().delete(done.id)
        } else {
            // Trip journal: auto name ("Home → Office") and the songs played.
            val songs = com.baleno.companion.util.Journal.takeSongs()
            val pts = runCatching { repo.db.points().forTrip(done.id) }.getOrDefault(emptyList())
            val name = if (pts.size >= 2) runCatching {
                com.baleno.companion.util.Journal.name(context, repo.prefs.current, pts.first().lat, pts.first().lon, pts.last().lat, pts.last().lon)
            }.getOrNull() else null
            done = done.copy(title = name ?: done.title, songs = songs.takeIf { it.isNotEmpty() }?.joinToString("\n") ?: done.songs)
            repo.db.trips().update(done)
        }
        flushMeters()
        lastFix?.let { saveParking(it.latitude, it.longitude) }
    }

    /** Harsh brake/accel location for the trip replay map. */
    private suspend fun recordEvent(tripId: Long, loc: Location, type: String, wall: Long) {
        runCatching { repo.db.events().insert(com.baleno.companion.data.TripEvent(tripId = tripId, time = wall, lat = loc.latitude, lon = loc.longitude, type = type)) }
    }

    /** Remember where the car stopped, for the "Where I parked" card. */
    fun saveParking(lat: Double, lon: Double) {
        repo.prefs.update { it.copy(parkLat = lat, parkLon = lon, parkTime = System.currentTimeMillis()) }
    }

    private suspend fun maybeSavePoint(t: Trip, loc: Location, kmh: Double, wall: Long) {
        val last = lastSavedPoint
        val due = last == null ||
            (wall - lastPointWall >= POINT_MIN_MS &&
                (last.distanceTo(loc) >= POINT_MIN_M || wall - lastPointWall >= POINT_MAX_MS))
        if (!due) return
        repo.db.points().insert(
            TrackPoint(
                tripId = t.id,
                time = wall,
                lat = loc.latitude,
                lon = loc.longitude,
                speedKmh = kmh,
                accuracyM = if (loc.hasAccuracy()) loc.accuracy else null,
            )
        )
        lastSavedPoint = loc
        lastPointWall = wall
    }

    /** The road's limit when known, otherwise your own setting. */
    private fun effectiveLimit(): Int = roadLimit ?: repo.prefs.current.speedLimitKmh

    private fun publish(kmh: Double, fix: Boolean) {
        val t = trip
        val limit = effectiveLimit()
        Live.status.value = LiveStatus(
            tracking = true,
            gpsFix = fix,
            speedKmh = kmh,
            overspeed = fix && kmh > limit + 2,
            tripId = t?.id,
            tripStart = t?.startTime,
            tripDistanceM = t?.distanceM ?: 0.0,
            tripMaxKmh = t?.maxSpeedKmh ?: 0.0,
            harshBrakes = t?.harshBrakes ?: 0,
            harshAccels = t?.harshAccels ?: 0,
            overspeedEvents = t?.overspeedEvents ?: 0,
            bearing = if (fix) lastBearing else null,
            roadAlert = if (System.currentTimeMillis() < roadUntil) roadText else null,
            ecoTip = if (System.currentTimeMillis() < ecoUntil) ecoText else null,
            ecoEvents = t?.ecoEvents ?: 0,
            accelMs2 = if (fix) smoothAccel else 0.0,
            tripMovingMs = t?.movingTimeMs ?: 0L,
            limitKmh = limit,
            roadLimit = fix && roadLimit != null,
        )
    }

    companion object {
        const val ROAD_ALERT_SHOW_MS = 12_000L
        const val ECO_TIP_SHOW_MS = 9_000L
        const val MAX_ACCURACY_M = 150f        // worse than this → "no fix" (first fixes are often rough)
        const val DISTANCE_ACCURACY_M = 35f     // only count distance from fixes at least this good
        const val STILL_KMH = 1.5
        const val START_KMH = 10.0
        const val START_FIXES = 3
        const val MOVING_KMH = 3.0
        const val MAX_GAP_S = 10.0
        const val MAX_JUMP_M = 500.0
        const val HARSH_BRAKE_MS2 = 4.0   // ~0.4 g
        const val HARSH_ACCEL_MS2 = 3.5
        const val HARSH_COOLDOWN_MS = 5_000L
        const val STOP_END_MS = 5 * 60_000L
        const val NO_FIX_END_MS = 5 * 60_000L
        const val NO_FIX_DISPLAY_MS = 5_000L
        const val TRIP_SAVE_MS = 5_000L
        const val POINT_MIN_MS = 3_000L
        const val POINT_MAX_MS = 30_000L
        const val POINT_MIN_M = 25f
        const val MIN_TRIP_M = 300.0
        const val POINT_RETENTION_MS = 180L * 86_400_000L  // keep GPS tracks ~6 months
    }
}
