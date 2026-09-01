package com.audionovel.app.data.local

import androidx.room.TypeConverter
import com.audionovel.app.domain.model.GenerationStatus

/**
 * Room type converters. Only [GenerationStatus] needs one — it is stored as its
 * enum name (`PENDING` / `GENERATING` / `DONE` / `FAILED`), which the resume
 * queries match against as string literals. Timestamps and durations are plain
 * `Long` and need no conversion.
 */
class Converters {

    @TypeConverter
    fun fromStatus(status: GenerationStatus): String = status.name

    @TypeConverter
    fun toStatus(value: String): GenerationStatus = GenerationStatus.valueOf(value)
}
