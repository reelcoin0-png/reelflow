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

@Entity(tableName = "upload_history_cache")
data class UploadHistoryEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val thumbnailUrl: String?,
    val localUriString: String?,
    val youtubeVideoId: String,
    val status: String,
    val errorMessage: String,
    val updatedAtEpochMs: Long
)

@Dao
interface UploadHistoryDao {
    @Query("SELECT * FROM upload_history_cache WHERE userId = :userId ORDER BY updatedAtEpochMs DESC")
    fun observeByUser(userId: String): Flow<List<UploadHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<UploadHistoryEntity>)

    @Query("DELETE FROM upload_history_cache WHERE userId = :userId")
    suspend fun clearForUser(userId: String)
}

@Database(
    entities = [UploadHistoryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class ReelsFlowDatabase : RoomDatabase() {
    abstract fun uploadHistoryDao(): UploadHistoryDao

    companion object {
        @Volatile
        private var instance: ReelsFlowDatabase? = null

        fun getInstance(context: Context): ReelsFlowDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ReelsFlowDatabase::class.java,
                    "reelsflow_local.db"
                ).build().also { instance = it }
            }
        }
    }
}
