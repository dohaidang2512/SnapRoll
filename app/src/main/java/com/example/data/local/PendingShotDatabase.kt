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

object ShotUploadStatus {
    const val PENDING = "PENDING"
    const val UPLOADING = "UPLOADING"
    const val FAILED = "FAILED"
    const val UPLOADED = "UPLOADED"
}

@Entity(tableName = "pending_shots")
data class PendingShotEntity(
    @PrimaryKey val photoId: String,
    val eventCode: String,
    val guestUid: String,
    val hostUid: String,
    val guestName: String,
    val preset: String,
    val dateStampText: String,
    val shotNumber: Int,
    val aspectRatio: Float,
    val width: Int,
    val height: Int,
    val thumbLocalPath: String,
    val fullLocalPath: String,
    val status: String = ShotUploadStatus.PENDING,
    val retryCount: Int = 0,
    val nextRetryAtMs: Long = 0L,
    val lastError: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Dao
interface PendingShotDao {
    @Query("SELECT * FROM pending_shots WHERE eventCode = :eventCode AND guestUid = :guestUid ORDER BY createdAtMs DESC")
    fun observeEventShots(eventCode: String, guestUid: String): Flow<List<PendingShotEntity>>

    @Query("SELECT * FROM pending_shots WHERE guestUid = :guestUid AND status != 'UPLOADED' ORDER BY createdAtMs ASC")
    fun observeUnsyncedForUser(guestUid: String): Flow<List<PendingShotEntity>>

    @Query("SELECT * FROM pending_shots WHERE guestUid = :guestUid AND status IN ('PENDING', 'FAILED') AND nextRetryAtMs <= :nowMs ORDER BY createdAtMs ASC LIMIT 5")
    suspend fun getDueUploads(guestUid: String, nowMs: Long): List<PendingShotEntity>

    @Query("SELECT * FROM pending_shots WHERE photoId = :photoId LIMIT 1")
    suspend fun getByPhotoId(photoId: String): PendingShotEntity?

    @Query("SELECT COUNT(*) FROM pending_shots WHERE eventCode = :eventCode AND guestUid = :guestUid AND status != 'UPLOADED'")
    fun observePendingCount(eventCode: String, guestUid: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(shot: PendingShotEntity)

    @Query("UPDATE pending_shots SET status = :status, retryCount = :retryCount, nextRetryAtMs = :nextRetryAtMs, lastError = :lastError WHERE photoId = :photoId")
    suspend fun updateUploadState(
        photoId: String,
        status: String,
        retryCount: Int,
        nextRetryAtMs: Long,
        lastError: String?
    )

    @Query("UPDATE pending_shots SET status = 'PENDING', retryCount = 0, nextRetryAtMs = 0, lastError = NULL WHERE guestUid = :guestUid AND status IN ('FAILED', 'UPLOADING')")
    suspend fun resetFailedForRetry(guestUid: String)

    @Query("UPDATE pending_shots SET status = 'PENDING', nextRetryAtMs = 0 WHERE guestUid = :guestUid AND status = 'UPLOADING'")
    suspend fun resetStuckUploading(guestUid: String)

    @Query("SELECT * FROM pending_shots WHERE eventCode = :eventCode AND guestUid = :guestUid")
    suspend fun getEventShotsOnce(eventCode: String, guestUid: String): List<PendingShotEntity>

    @Query("DELETE FROM pending_shots WHERE photoId = :photoId")
    suspend fun deleteByPhotoId(photoId: String)

    @Query("DELETE FROM pending_shots WHERE eventCode = :eventCode AND guestUid = :guestUid")
    suspend fun deleteByEventCode(eventCode: String, guestUid: String)
}

@Database(entities = [PendingShotEntity::class], version = 1, exportSchema = false)
abstract class SnapRollLocalDatabase : RoomDatabase() {
    abstract fun pendingShotDao(): PendingShotDao

    companion object {
        @Volatile
        private var INSTANCE: SnapRollLocalDatabase? = null

        fun getInstance(context: Context): SnapRollLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SnapRollLocalDatabase::class.java,
                    "snaproll_offline_queue.db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { INSTANCE = it }
            }
        }
    }
}
