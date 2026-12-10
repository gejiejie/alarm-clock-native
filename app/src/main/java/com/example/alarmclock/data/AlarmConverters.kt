package com.example.alarmclock.data

import androidx.room.TypeConverter
import com.example.alarmclock.model.AlarmSound
import com.example.alarmclock.model.RepeatType

/** Room 列转换：枚举以名称存储，读回时容错到默认值。 */
class AlarmConverters {

    @TypeConverter
    fun fromRepeatType(value: RepeatType): String = value.name

    @TypeConverter
    fun toRepeatType(value: String): RepeatType =
        runCatching { RepeatType.valueOf(value) }.getOrDefault(RepeatType.ONCE)

    @TypeConverter
    fun fromAlarmSound(value: AlarmSound): String = value.name

    @TypeConverter
    fun toAlarmSound(value: String): AlarmSound =
        runCatching { AlarmSound.valueOf(value) }.getOrDefault(AlarmSound.SYSTEM_DEFAULT)
}
