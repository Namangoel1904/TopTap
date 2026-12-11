package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LogEntryDao {

    @Query("SELECT * FROM log_entries ORDER BY createdAt DESC")
    fun observeAllEntries(): Flow<List<LogEntryEntity>>

    @Query("SELECT * FROM log_entries ORDER BY createdAt DESC")
    suspend fun getAllEntriesOnce(): List<LogEntryEntity>

    @Query("SELECT * FROM log_entries WHERE id = :id")
    fun observeEntryById(id: Long): Flow<LogEntryEntity?>

    @Query("SELECT * FROM log_entries WHERE id = :id")
    suspend fun getEntryById(id: Long): LogEntryEntity?

    @Query("SELECT * FROM log_entries WHERE syncStatus IN (:statuses) ORDER BY createdAt ASC")
    suspend fun getEntriesByStatuses(statuses: List<SyncStatus>): List<LogEntryEntity>

    @Query("SELECT * FROM log_entries WHERE createdAt >= :startOfDayMillis ORDER BY createdAt DESC")
    fun observeEntriesSince(startOfDayMillis: Long): Flow<List<LogEntryEntity>>

    @Query("SELECT * FROM log_entries WHERE createdAt >= :startOfDayMillis ORDER BY createdAt ASC")
    suspend fun getEntriesSince(startOfDayMillis: Long): List<LogEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: LogEntryEntity): Long

    @Update
    suspend fun update(entry: LogEntryEntity)

    @Query("DELETE FROM log_entries WHERE id = :id")
    suspend fun deleteById(id: Long)
}
