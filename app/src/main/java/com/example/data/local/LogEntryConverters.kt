package com.example.data.local

import androidx.room.TypeConverter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

class LogEntryConverters {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val tasksListType = Types.newParameterizedType(List::class.java, ExtractedTask::class.java)
    private val tasksAdapter = moshi.adapter<List<ExtractedTask>>(tasksListType)

    private val tagsListType = Types.newParameterizedType(List::class.java, String::class.java)
    private val tagsAdapter = moshi.adapter<List<String>>(tagsListType)

    @TypeConverter
    fun fromCategory(value: LogCategory): String = value.name

    @TypeConverter
    fun toCategory(value: String): LogCategory =
        runCatching { LogCategory.valueOf(value) }.getOrDefault(LogCategory.RAW)

    @TypeConverter
    fun fromSyncStatus(value: SyncStatus): String = value.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus =
        runCatching { SyncStatus.valueOf(value) }.getOrDefault(SyncStatus.PENDING)

    @TypeConverter
    fun fromExtractedTasks(tasks: List<ExtractedTask>): String =
        tasksAdapter.toJson(tasks)

    @TypeConverter
    fun toExtractedTasks(json: String?): List<ExtractedTask> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { tasksAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())
    }

    @TypeConverter
    fun fromTags(tags: List<String>): String =
        tagsAdapter.toJson(tags)

    @TypeConverter
    fun toTags(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { tagsAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())
    }
}
