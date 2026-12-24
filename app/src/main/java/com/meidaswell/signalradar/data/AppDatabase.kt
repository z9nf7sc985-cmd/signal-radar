package com.meidaswell.signalradar.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [SignalEntity::class, SightingEntity::class],
    version = 6,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun signalDao(): SignalDao
    abstract fun sightingDao(): SightingDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE signals ADD COLUMN category TEXT NOT NULL DEFAULT 'UNKNOWN'")
                db.execSQL("ALTER TABLE signals ADD COLUMN categoryReason TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN manualCategory INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE signals ADD COLUMN emergencySubtag TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN tagGroup TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE signals ADD COLUMN linkedParentId TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN linkConfidence INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE signals ADD COLUMN licensePlate TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN photoPath TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE signals ADD COLUMN trackerType TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN trackerAway INTEGER")
                db.execSQL("ALTER TABLE signals ADD COLUMN trackerFingerprint TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN followScore INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE signals ADD COLUMN followSummary TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN followReasons TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN ridingAlong INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE signals ADD COLUMN baseline INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sightings ADD COLUMN headingDeg REAL")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE signals ADD COLUMN motionClass TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN motionSpreadM REAL")
                db.execSQL("ALTER TABLE signals ADD COLUMN detectTags TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN advFingerprint TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN advSummary TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN advLinkable INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE signals ADD COLUMN clusterId TEXT")
                db.execSQL("ALTER TABLE signals ADD COLUMN smoothRssi INTEGER")
                db.execSQL("ALTER TABLE signals ADD COLUMN closingDbPerSec REAL")
                db.execSQL("ALTER TABLE signals ADD COLUMN wifiFreqMhz INTEGER")
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "signal_radar.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
