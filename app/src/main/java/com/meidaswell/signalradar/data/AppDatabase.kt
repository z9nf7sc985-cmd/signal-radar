package com.meidaswell.signalradar.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [SignalEntity::class, SightingEntity::class],
    version = 3,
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

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "signal_radar.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
