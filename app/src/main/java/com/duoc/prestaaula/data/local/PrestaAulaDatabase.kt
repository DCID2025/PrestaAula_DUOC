package com.duoc.prestaaula.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.duoc.prestaaula.data.local.entity.AvailabilityEntity
import com.duoc.prestaaula.data.local.entity.EquipmentEntity
import com.duoc.prestaaula.data.local.entity.LoanEntity
import com.duoc.prestaaula.data.local.entity.UserEntity

@Database(
    entities = [
        UserEntity::class, EquipmentEntity::class, LoanEntity::class, AvailabilityEntity::class,
        CachedSnapshot::class
    ],
    version = 2,
    exportSchema = false
)
abstract class PrestaAulaDatabase : RoomDatabase() {
    abstract fun snapshotDao(): SnapshotDao

    companion object {
        private val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS resource_snapshots " +
                        "(cacheKey TEXT NOT NULL PRIMARY KEY, payload TEXT NOT NULL)"
                )
            }
        }

        @Volatile
        private var INSTANCE: PrestaAulaDatabase? = null

        fun getInstance(context: Context): PrestaAulaDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PrestaAulaDatabase::class.java,
                    "prestaaula.db"
                ).addMigrations(migration1To2).build().also { INSTANCE = it }
            }
    }
}
