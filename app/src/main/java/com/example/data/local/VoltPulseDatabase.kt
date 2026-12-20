package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "telemetry_snapshots")
data class TelemetrySnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long,
    val batteryPct: Int,
    val isCharging: Boolean,
    val currentMa: Float,
    val voltageMv: Int,
    val powerWatts: Float,
    val temperatureC: Float,
    val ramUsedPct: Float,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val deepSleepPct: Float
)

@Dao
interface TelemetrySnapshotDao {
    @Query("SELECT * FROM telemetry_snapshots ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecentSnapshots(limit: Int = 120): Flow<List<TelemetrySnapshotEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSnapshot(snapshot: TelemetrySnapshotEntity)

    @Query("DELETE FROM telemetry_snapshots WHERE id NOT IN (SELECT id FROM telemetry_snapshots ORDER BY timestampMs DESC LIMIT :keepCount)")
    suspend fun pruneOldSnapshots(keepCount: Int = 1500)

    @Query("DELETE FROM telemetry_snapshots")
    suspend fun clearAll()
}

@Database(
    entities = [TelemetrySnapshotEntity::class],
    version = 1,
    exportSchema = false
)
abstract class VoltPulseDatabase : RoomDatabase() {
    abstract fun snapshotDao(): TelemetrySnapshotDao

    companion object {
        @Volatile
        private var INSTANCE: VoltPulseDatabase? = null

        fun getInstance(context: Context): VoltPulseDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VoltPulseDatabase::class.java,
                    "voltpulse_telemetry.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
