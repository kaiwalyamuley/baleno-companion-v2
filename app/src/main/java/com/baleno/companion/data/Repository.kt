package com.baleno.companion.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class Repository(val db: AppDatabase, val prefs: Prefs) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settings: StateFlow<Settings> = prefs.settings
    val trips: Flow<List<Trip>> = db.trips().observeAll()
    val maintenance: Flow<List<MaintenanceItem>> = db.maintenance().observeAll()
    val fuel: Flow<List<FuelEntry>> = db.fuel().observeAll()

    fun odometerKm(): Double = odometerKm(prefs.current)

    suspend fun trackPoints(tripId: Long): List<TrackPoint> = db.points().forTrip(tripId)

    fun deleteTrip(id: Long) = scope.launch { db.trips().delete(id) }

    /** Trip journal edits (note, star, name). */
    fun updateTrip(trip: Trip) = scope.launch { db.trips().update(trip) }

    fun calibrateOdometer(km: Double) =
        prefs.update { it.copy(odoBaseKm = km, gpsAtBaseM = it.gpsTotalM) }

    fun addMaintenance(name: String, intervalKm: Int?, intervalDays: Int?) = scope.launch {
        db.maintenance().insert(MaintenanceItem(name = name, intervalKm = intervalKm, intervalDays = intervalDays))
    }

    val serviceLog: Flow<List<ServiceRecord>> = db.serviceLog().observeAll()

    fun markDone(item: MaintenanceItem) = scope.launch {
        val now = System.currentTimeMillis()
        val odo = odometerKm()
        db.maintenance().update(item.copy(lastDoneKm = odo, lastDoneDate = now))
        db.serviceLog().insert(ServiceRecord(itemName = item.name, time = now, odometerKm = odo))
    }

    fun deleteServiceRecord(r: ServiceRecord) = scope.launch { db.serviceLog().delete(r) }

    fun deleteMaintenance(item: MaintenanceItem) = scope.launch { db.maintenance().delete(item) }

    /** Logging a fill with the real odometer reading also corrects GPS drift in the odometer. */
    fun addFuel(entry: FuelEntry) = scope.launch {
        db.fuel().insert(entry)
        calibrateOdometer(entry.odometerKm)
        prefs.update { it.copy(fuelPricePerL = entry.pricePerLitre) }
    }

    fun deleteFuel(entry: FuelEntry) = scope.launch { db.fuel().delete(entry) }

    fun seedIfNeeded() {
        if (prefs.current.seeded) return
        scope.launch {
            // Generic intervals — check your Baleno owner's manual / service booklet and edit as needed.
            db.maintenance().insertAll(
                listOf(
                    MaintenanceItem(name = "Engine oil + oil filter", intervalKm = 10_000, intervalDays = 365),
                    MaintenanceItem(name = "Air filter", intervalKm = 20_000, intervalDays = null),
                    MaintenanceItem(name = "Tyre rotation & alignment", intervalKm = 10_000, intervalDays = null),
                    MaintenanceItem(name = "Brake check", intervalKm = 20_000, intervalDays = null),
                    MaintenanceItem(name = "Spark plugs", intervalKm = 40_000, intervalDays = null),
                    MaintenanceItem(name = "Coolant", intervalKm = 40_000, intervalDays = null),
                    MaintenanceItem(name = "Insurance renewal", intervalKm = null, intervalDays = 365),
                    MaintenanceItem(name = "PUC certificate", intervalKm = null, intervalDays = 365),
                )
            )
            prefs.update { it.copy(seeded = true) }
        }
    }

    companion object {
        fun odometerKm(s: Settings): Double = s.odoBaseKm + (s.gpsTotalM - s.gpsAtBaseM) / 1000.0
    }
}

data class FuelStats(val avgKmpl: Double?, val totalSpend: Double, val totalLitres: Double)

/** Mileage from full-tank to full-tank fills (the only accurate way without a fuel-level sensor). */
fun fuelStats(entries: List<FuelEntry>): FuelStats {
    val sorted = entries.sortedBy { it.odometerKm }
    var distance = 0.0
    var litres = 0.0
    var lastFullOdo: Double? = null
    var pending = 0.0
    for (e in sorted) {
        val base = lastFullOdo
        if (base == null) {
            if (e.fullTank) lastFullOdo = e.odometerKm
            continue
        }
        pending += e.litres
        if (e.fullTank) {
            distance += e.odometerKm - base
            litres += pending
            pending = 0.0
            lastFullOdo = e.odometerKm
        }
    }
    return FuelStats(
        avgKmpl = if (litres > 0 && distance > 0) distance / litres else null,
        totalSpend = entries.sumOf { it.total },
        totalLitres = entries.sumOf { it.litres },
    )
}
