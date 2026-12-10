package com.example.alarmclock.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.alarmclock.data.Alarm
import com.example.alarmclock.receiver.AlarmReceiver

/** 精确闹钟调度。Android 12+ 若未授予精确闹钟权限，退化为非精确调度并记录日志。 */
object AlarmScheduler {

    private const val TAG = "AlarmScheduler"

    /** 延时触发的 requestCode 偏移量，与正常闹钟错开，互不覆盖。 */
    private const val SNOOZE_REQUEST_OFFSET = 0x5A0E

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return am.canScheduleExactAlarms()
    }

    fun schedule(context: Context, alarm: Alarm) {
        if (!alarm.enabled) {
            cancel(context, alarm)
            return
        }
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt =
            if (alarm.nextTriggerAt > System.currentTimeMillis()) alarm.nextTriggerAt
            else alarm.nextTriggerMillis()
        val pi = pendingIntent(context, alarm)

        try {
            if (canScheduleExact(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                Log.d(TAG, "精确调度 ${alarm.timeString()} -> $triggerAt")
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                Log.w(TAG, "缺少精确闹钟权限，退化为非精确调度")
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            Log.w(TAG, "精确调度被拒，退化为非精确调度: ${e.message}")
        }
    }

    fun cancel(context: Context, alarm: Alarm) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(context, alarm))
        // 顺带撤掉可能存在的延时触发，避免删了闹钟还在响
        am.cancel(snoozePendingIntent(context, alarm))
    }

    /**
     * 延时响铃：只在系统里挂一个一次性的定时触发，**不写数据库、不新增闹钟记录**。
     * 用独立 requestCode 与正常闹钟区分，因此不会覆盖原闹钟的调度。
     */
    fun scheduleSnooze(context: Context, alarm: Alarm, minutes: Int) {
        if (minutes <= 0) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = System.currentTimeMillis() + minutes * 60_000L
        val pi = snoozePendingIntent(context, alarm)
        try {
            if (canScheduleExact(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
            Log.d(TAG, "延时 ${minutes} 分钟 -> $triggerAt")
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            Log.w(TAG, "延时降级为非精确调度: ${e.message}")
        }
    }

    private fun snoozePendingIntent(context: Context, alarm: Alarm): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_FIRE
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarm.id)
            putExtra(AlarmReceiver.EXTRA_LABEL, alarm.label)
            putExtra(AlarmReceiver.EXTRA_TIME, alarm.timeString())
            putExtra(AlarmReceiver.EXTRA_SOUND, alarm.sound.name)
            putExtra(AlarmReceiver.EXTRA_VIBRATE, alarm.vibrate)
            putExtra(AlarmReceiver.EXTRA_SNOOZE, alarm.snoozeMinutes)
            putExtra(AlarmReceiver.EXTRA_IS_SNOOZE, true)
        }
        return PendingIntent.getBroadcast(
            context,
            alarm.id.hashCode() + SNOOZE_REQUEST_OFFSET,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * 把闹钟的关键字段一并放进 Intent：响铃服务需要 label/时间/铃声/震动/延时，
     * 这样 AlarmReceiver 收到广播后可以立刻起服务，不必先查数据库。
     */
    private fun pendingIntent(context: Context, alarm: Alarm): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_FIRE
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarm.id)
            putExtra(AlarmReceiver.EXTRA_LABEL, alarm.label)
            putExtra(AlarmReceiver.EXTRA_TIME, alarm.timeString())
            putExtra(AlarmReceiver.EXTRA_SOUND, alarm.sound.name)
            putExtra(AlarmReceiver.EXTRA_VIBRATE, alarm.vibrate)
            putExtra(AlarmReceiver.EXTRA_SNOOZE, alarm.snoozeMinutes)
        }
        return PendingIntent.getBroadcast(
            context,
            alarm.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
