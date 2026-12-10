package com.example.alarmclock.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.alarmclock.AlarmApplication
import kotlinx.coroutines.launch

/**
 * 开机、系统时间变更、应用升级后重建闹钟调度。
 * 不做这一步，重启手机后所有闹钟都会失效。
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in WATCHED) return

        val app = context.applicationContext as AlarmApplication
        val pending = goAsync()
        app.appScope.launch {
            try {
                app.repository.rescheduleAll()
                Log.d(TAG, "调度已重建（$action）")
            } catch (e: Exception) {
                Log.e(TAG, "重建调度失败", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "BootReceiver"
        private val WATCHED = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
    }
}
