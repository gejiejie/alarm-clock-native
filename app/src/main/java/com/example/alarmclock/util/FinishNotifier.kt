package com.example.alarmclock.util

import android.content.Context
import android.util.Log
import android.widget.Toast
import com.example.alarmclock.service.TimerRingService

/**
 * 倒计时结束的提醒入口。
 *
 * 真正的声音/震动/响铃页都交给 [TimerRingService]（可以按音量键或电源键关掉），
 * 这里只负责起服务，并在 App 里顺手弹一句 Toast。
 */
object FinishNotifier {

    private const val TAG = "FinishNotifier"

    fun notify(context: Context, title: String) {
        TimerRingService.start(context, title)
        runCatching { Toast.makeText(context, title, Toast.LENGTH_LONG).show() }
            .onFailure { Log.w(TAG, "弹 Toast 失败", it) }
    }
}
