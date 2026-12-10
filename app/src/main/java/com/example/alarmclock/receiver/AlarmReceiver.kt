package com.example.alarmclock.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.alarmclock.AlarmApplication
import com.example.alarmclock.model.RepeatType
import com.example.alarmclock.service.AlarmService
import com.example.alarmclock.util.AlarmScheduler
import kotlinx.coroutines.launch

/**
 * 三类广播入口：
 *  FIRE   —— AlarmManager 到点触发，立即起前台服务响铃
 *  SNOOZE —— 通知上的「延时」，复制出一个 N 分钟后的仅一次闹钟
 *  DISMISS—— 通知上的「关闭」，停止响铃
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val alarmId = intent.getStringExtra(EXTRA_ALARM_ID)
        if (action == null || alarmId == null) return
        val app = context.applicationContext as AlarmApplication

        if (action == ACTION_FIRE) {
            // 同步启动响铃，不等数据库查询，避免响铃延迟
            AlarmService.start(
                context = context,
                alarmId = alarmId,
                label = intent.getStringExtra(EXTRA_LABEL) ?: "闹钟",
                timeText = intent.getStringExtra(EXTRA_TIME) ?: "",
                soundName = intent.getStringExtra(EXTRA_SOUND) ?: "SYSTEM_DEFAULT",
                vibrate = intent.getBooleanExtra(EXTRA_VIBRATE, true),
                snoozeMinutes = intent.getIntExtra(EXTRA_SNOOZE, 5)
            )
            // 延时触发的这一次响铃不改变闹钟的启用状态：
            // 原闹钟此时通常已被自动关闭，若再推进一次会把用户手动重新打开的闹钟又关掉
            if (intent.getBooleanExtra(EXTRA_IS_SNOOZE, false)) return
            // 再异步推进状态：一次性闹钟自动关闭，重复闹钟排下一次
            val pending = goAsync()
            app.appScope.launch {
                try {
                    val alarm = app.repository.getById(alarmId)
                    if (alarm != null) {
                        if (alarm.repeatType == RepeatType.ONCE) {
                            app.repository.setEnabled(alarm, false)
                        } else {
                            app.repository.setEnabled(alarm, true)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "推进闹钟状态失败", e)
                } finally {
                    pending.finish()
                }
            }
            return
        }

        val pending = goAsync()
        app.appScope.launch {
            try {
                when (action) {
                    ACTION_DISMISS -> {
                        AlarmService.stop(context)
                    }

                    ACTION_SNOOZE -> {
                        AlarmService.stop(context)
                        val alarm = app.repository.getById(alarmId)
                        val minutes = intent.getIntExtra(EXTRA_SNOOZE, alarm?.snoozeMinutes ?: 5)
                        if (alarm != null && minutes > 0) {
                            // 只挂一次性定时触发，不新建闹钟记录，列表里不会多出重复条目
                            AlarmScheduler.scheduleSnooze(context, alarm, minutes)
                            Log.d(TAG, "已安排 ${minutes} 分钟后再响")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "处理通知操作失败", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "AlarmReceiver"

        const val ACTION_FIRE = "com.example.alarmclock.action.FIRE"
        const val ACTION_SNOOZE = "com.example.alarmclock.action.SNOOZE"
        const val ACTION_DISMISS = "com.example.alarmclock.action.DISMISS"

        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_TIME = "extra_time"
        const val EXTRA_SOUND = "extra_sound"
        const val EXTRA_VIBRATE = "extra_vibrate"
        const val EXTRA_SNOOZE = "extra_snooze"
        const val EXTRA_IS_SNOOZE = "extra_is_snooze"
    }
}
