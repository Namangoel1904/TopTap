package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [LogEntryEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(LogEntryConverters::class)
abstract class TapLogDatabase : RoomDatabase() {
    abstract fun logEntryDao(): LogEntryDao

    companion object {
        @Volatile
        private var INSTANCE: TapLogDatabase? = null

        fun getInstance(context: Context): TapLogDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TapLogDatabase::class.java,
                    "taplog_database"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
