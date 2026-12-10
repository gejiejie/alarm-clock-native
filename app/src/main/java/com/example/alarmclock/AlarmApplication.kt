package com.example.alarmclock

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.alarmclock.data.AlarmDatabase
import com.example.alarmclock.data.AlarmRepository
import com.example.alarmclock.data.SettingsPreferences
import com.example.alarmclock.service.FloatingTimerService
import com.example.alarmclock.util.TimerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * 应用入口。用一个显式创建的仓库实例代替 DI 框架：
 * 闹钟应用只需要一个 Repository + 一个设置存储，手动持有比注解处理更简单、编译更快。
 */
class AlarmApplication : Application() {

    lateinit var repository: AlarmRepository
        private set

    lateinit var settings: SettingsPreferences
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val dao = AlarmDatabase.get(this).alarmDao()
        repository = AlarmRepository(dao, this)
        settings = SettingsPreferences(this)

        // 倒计时状态挂到应用级单例上，切 tab / 退到后台都不会丢
        TimerEngine.attach(this)

        // App 整体前后台切换 → 悬浮小窗跟着收/放（进程级，不用每个 Activity 都写一遍）
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                FloatingTimerService.setHostInForeground(this@AlarmApplication, true)
            }

            override fun onStop(owner: LifecycleOwner) {
                FloatingTimerService.setHostInForeground(this@AlarmApplication, false)
            }
        })
    }
}
