package com.example.alarmclock.model

import java.time.DayOfWeek
import java.time.LocalDate

/** 重复方式。 */
enum class RepeatType(val label: String) {
    ONCE("仅一次"),
    DAILY("每天"),
    WEEKDAYS("工作日"),
    WEEKENDS("周末"),
    CUSTOM("自定义");

    /** 判断某一天是否需要响铃。ONCE/DAILY 恒为 true，由调用方再用“是否已过点”过滤。 */
    fun matches(date: LocalDate, mask: Int): Boolean {
        val value = date.dayOfWeek.value // MONDAY=1 ... SUNDAY=7
        return when (this) {
            ONCE, DAILY -> true
            WEEKDAYS -> value in 1..5
            WEEKENDS -> value in 6..7
            CUSTOM -> if (mask == 0) true else (mask and (1 shl (value - 1))) != 0
        }
    }
}

/** 铃声来源。第一版统一使用系统铃声，避免内置音频文件体积与版权问题。 */
enum class AlarmSound(val label: String) {
    SYSTEM_DEFAULT("系统闹钟铃声"),
    RINGTONE("来电铃声"),
    NOTIFICATION("通知提示音")
}

/** 把一组星期转成位掩码：bit0=周一 ... bit6=周日。 */
fun maskOf(days: Set<DayOfWeek>): Int =
    days.fold(0) { acc, d -> acc or (1 shl (d.value - 1)) }

fun daysOf(mask: Int): Set<DayOfWeek> =
    DayOfWeek.values().filter { (mask and (1 shl (it.value - 1))) != 0 }.toSet()
