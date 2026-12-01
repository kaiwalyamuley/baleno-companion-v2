package com.baleno.companion.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Trip::class, TrackPoint::class, MaintenanceItem::class, FuelEntry::class, ServiceRecord::class, TripEvent::class],
    version = 4,
    // Two editions build in parallel and would race on the same schema JSON file.
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun trips(): TripDao
    abstract fun points(): TrackPointDao
    abstract fun maintenance(): MaintenanceDao
    abstract fun fuel(): FuelDao
    abstract fun serviceLog(): ServiceLogDao
    abstract fun events(): TripEventDao

    companion object {
        /** v4: trip journal (name, note, star, weather, songs). Keeps all trips. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trips ADD COLUMN title TEXT")
                db.execSQL("ALTER TABLE trips ADD COLUMN note TEXT")
                db.execSQL("ALTER TABLE trips ADD COLUMN starred INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE trips ADD COLUMN weather TEXT")
                db.execSQL("ALTER TABLE trips ADD COLUMN songs TEXT")
            }
        }

        /** v3: where harsh braking / acceleration happened (for the trip replay map). */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `trip_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`tripId` INTEGER NOT NULL, `time` INTEGER NOT NULL, `lat` REAL NOT NULL, `lon` REAL NOT NULL, `type` TEXT NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trip_events_tripId` ON `trip_events` (`tripId`)")
            }
        }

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
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
    }
}
