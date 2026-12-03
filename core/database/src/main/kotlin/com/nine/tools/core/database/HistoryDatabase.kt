package com.nine.tools.core.database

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

@Entity(tableName = "processing_history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: String,
    val operationNameFa: String,
    val operationNameEn: String,
    val inputFileName: String,
    val outputFileName: String,
    val outputPath: String,
    val outputUri: String,
    val mimeType: String,
    val outputSizeBytes: Long,
    val success: Boolean,
    val detailMessage: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Dao
interface HistoryDao {
    @Query("SELECT * FROM processing_history ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: HistoryEntity): Long

    @Query("DELETE FROM processing_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM processing_history")
    suspend fun clearAll()
}

@Database(entities = [HistoryEntity::class], version = 1, exportSchema = false)
abstract class NineToolsDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao

    companion object {
        @Volatile
        private var INSTANCE: NineToolsDatabase? = null

        fun getInstance(context: Context): NineToolsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NineToolsDatabase::class.java,
                    "nine_tools.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class HistoryRepository(private val dao: HistoryDao) {
    val allHistory: Flow<List<HistoryEntity>> = dao.observeAll()

    suspend fun recordSuccess(
        categoryId: String,
        operationNameFa: String,
        operationNameEn: String,
        inputFileName: String,
        outputFileName: String,
        outputPath: String,
        outputUri: String,
        mimeType: String,
        outputSizeBytes: Long,
        detailMessage: String = ""
    ) {
        dao.insert(
            HistoryEntity(
                categoryId = categoryId,
                operationNameFa = operationNameFa,
                operationNameEn = operationNameEn,
                inputFileName = inputFileName,
                outputFileName = outputFileName,
                outputPath = outputPath,
                outputUri = outputUri,
                mimeType = mimeType,
                outputSizeBytes = outputSizeBytes,
                success = true,
                detailMessage = detailMessage
            )
        )
    }

    suspend fun recordFailure(
        categoryId: String,
        operationNameFa: String,
        operationNameEn: String,
        inputFileName: String,
        detailMessage: String
    ) {
        dao.insert(
            HistoryEntity(
                categoryId = categoryId,
                operationNameFa = operationNameFa,
                operationNameEn = operationNameEn,
                inputFileName = inputFileName,
                outputFileName = "",
                outputPath = "",
                outputUri = "",
                mimeType = "",
                outputSizeBytes = 0L,
                success = false,
                detailMessage = detailMessage
            )
        )
    }

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun clearAll() = dao.clearAll()
}
