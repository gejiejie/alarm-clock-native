package com.example.alarmclock.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.alarmclock.model.AlarmSound
import com.example.alarmclock.model.RepeatType
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

@Entity(tableName = "alarms")
data class Alarm(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val hour: Int = 7,
    val minute: Int = 0,
    val second: Int = 0,
    val label: String = "闹钟",
    val enabled: Boolean = true,
    val repeatType: RepeatType = RepeatType.ONCE,
    val repeatDaysMask: Int = 0,
    val snoozeMinutes: Int = 5,
    val sound: AlarmSound = AlarmSound.SYSTEM_DEFAULT,
    val vibrate: Boolean = true,
    val nextTriggerAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
) {

    /** 形如 07:30:00。 */
    fun timeString(): String =
        String.format(Locale.US, "%02d:%02d:%02d", hour, minute, second)

    fun repeatLabel(): String = when (repeatType) {
        RepeatType.CUSTOM -> {
            if (repeatDaysMask == 0) "自定义（未选择）"
            else (1..7)
                .filter { (repeatDaysMask and (1 shl (it - 1))) != 0 }
                .joinToString(" ") { weekLabel(it) }
        }
        else -> repeatType.label
    }

    /**
     * 计算下一次触发时间戳（毫秒）。
     * 从 from 之后开始逐天寻找第一个满足重复规则、且时刻晚于 from 的那一天。
     */
    fun nextTriggerMillis(from: LocalDateTime = LocalDateTime.now()): Long {
        val time = LocalTime.of(hour, minute, second)
        for (offset in 0L..8L) {
            val date = from.toLocalDate().plusDays(offset)
            if (!repeatType.matches(date, repeatDaysMask)) continue
            val candidate = LocalDateTime.of(date, time)
            if (candidate.isAfter(from)) {
                return candidate.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }
        }
        // 理论上不会走到这里，兜底给一周后
        return LocalDateTime.of(from.toLocalDate().plusDays(7), time)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    companion object {
        fun weekLabel(dow: Int): String = when (dow) {
            1 -> "一"
            2 -> "二"
            3 -> "三"
            4 -> "四"
            5 -> "五"
            6 -> "六"
            else -> "日"
        }
    }
}
