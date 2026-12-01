package com.baleno.companion.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Trip::class, TrackPoint::class, MaintenanceItem::class, FuelEntry::class, ServiceRecord::class],
    version = 2,
    // Two editions build in parallel and would race on the same schema JSON file.
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun trips(): TripDao
    abstract fun points(): TrackPointDao
    abstract fun maintenance(): MaintenanceDao
    abstract fun fuel(): FuelDao
    abstract fun serviceLog(): ServiceLogDao

    companion object {
        /** v2: eco score per trip + service history. Keeps all existing trips. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trips ADD COLUMN ecoEvents INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS service_log (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "itemName TEXT NOT NULL, time INTEGER NOT NULL, odometerKm REAL NOT NULL)"
                )
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "baleno.db")
                // WAL survives sudden power loss (ignition off) far better than the rollback journal.
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
